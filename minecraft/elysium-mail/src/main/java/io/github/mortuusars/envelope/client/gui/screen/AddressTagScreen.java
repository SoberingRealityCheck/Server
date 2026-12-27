package io.github.mortuusars.envelope.client.gui.screen;

import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.RenderPipelines;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.mortuusars.envelope.Envelope;
import io.github.mortuusars.envelope.client.gui.widget.AddressBoxSuggestions;
import io.github.mortuusars.envelope.world.mail.address.type.ServiceAddress;
import io.github.mortuusars.mortaar.client.Minecrft;
import io.github.mortuusars.envelope.util.Colors;
import io.github.mortuusars.envelope.world.mail.address.Address;
import io.github.mortuusars.envelope.world.mail.address.AddressFormatter;
import io.github.mortuusars.envelope.world.mail.address.AllAddresses;
import io.github.mortuusars.envelope.network.packet.serverbound.ServerboundAddressTagApplyPacket;
import io.github.mortuusars.envelope.world.mail.address.type.BlockAddress;
import io.github.mortuusars.mortaar.client.gui.Sprites;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.stream.Collectors;

public class AddressTagScreen extends Screen {
    public static final Identifier TEXTURE = Envelope.resource("textures/gui/address_tag.png");

    public static final WidgetSprites CONFIRM_BUTTON_SPRITES = Sprites.threeStates(Envelope.resource("address_tag/confirm"));

    protected final InteractionHand hand;
    protected final ItemStack tag;
    protected final AllAddresses knownAddresses;
    protected Optional<Address> existingAddress;

    protected int imageWidth, imageHeight;
    protected int leftPos, topPos;
    protected int titleLabelX, titleLabelY;

    protected EditBox addressBox;
    protected AddressBoxSuggestions suggestions;
    protected ImageButton confirmButton;

    protected Optional<Address> matchedKnownAddress = Optional.empty();
    protected @Nullable String currentSuggestion;

    public AddressTagScreen(InteractionHand hand, AllAddresses knownAddresses, Component title) {
        super(title);
        this.hand = hand;
        this.tag = Minecrft.player().getItemInHand(hand).copy(); // Copying to not cause client/server desync if edits are canceled.
        this.knownAddresses = knownAddresses;
        this.existingAddress = Optional.ofNullable(tag.get(Envelope.DataComponents.ADDRESS_TAG_ADDRESS));
    }

    @Override
    protected void init() {
        imageWidth = 186;
        imageHeight = 40;
        leftPos = (width - imageWidth) / 2;
        topPos = (height - imageHeight) / 2;
        titleLabelX = leftPos + 12;
        titleLabelY = topPos + 6;

        addressBox = new EditBox(font, leftPos + 26, topPos + 21, 125, 9, Component.empty());
        addressBox.setValue(getInitialAddressValue());
        addressBox.setMaxLength(BlockAddress.MAX_LENGTH);
        addressBox.setTextColor(Colors.WHITE);
        addressBox.setResponder(this::addressTextChanged);
        addressBox.setBordered(false);
        addressBox.setCanLoseFocus(false);
        addRenderableWidget(addressBox);

        suggestions = new AddressBoxSuggestions(addressBox, getAddressesForSuggestions(), 6);
        suggestions.update();

        confirmButton = new ImageButton(leftPos + 158, topPos + 17, 16, 16, CONFIRM_BUTTON_SPRITES,
              button -> confirm(), Component.translatable("gui.envelope.confirm"));
        confirmButton.setTooltip(Tooltip.create(Component.translatable("gui.envelope.confirm")));
        addRenderableWidget(confirmButton);

        setInitialFocus(addressBox);

        addressTextChanged(addressBox.getValue());
    }

    // --

    protected ItemStack getTargetPreview() {
        return tag;
    }

    // -- Address

    protected String getCurrentAddressId() {
        return addressBox.getValue().trim();
    }

    protected String getInitialAddressValue() {
        return existingAddress
              .map(Address::getString)
              .orElse("");
    }

    protected Optional<Address> getMatchedKnownAddress() {
        return matchedKnownAddress;
    }

    protected Optional<Address> getOrCreateAddressFromCurrentValue() {
        String addressId = getCurrentAddressId().trim();
        if (addressId.isBlank()) {
            return Optional.empty();
        }

        return getMatchedKnownAddress().or(() -> Optional.of(new BlockAddress(addressId)));
    }

    protected AllAddresses getAddressesForSuggestions() {
        return new AllAddresses(
              knownAddresses.blocks(),
              knownAddresses.players(),
              knownAddresses.services().stream()
                    .filter(address -> ServiceAddress.isEnabled(address) && !address.isHidden())
                    .collect(Collectors.toSet()));
    }

    protected boolean isRenaming() {
        return existingAddress.isPresent();
    }

    protected boolean isCurrentIdSameAsExistingAddress() {
        return existingAddress
              .map(address -> address.matches(getCurrentAddressId().trim()))
              .orElse(false);
    }

    protected void updateItem() {
        getOrCreateAddressFromCurrentValue().ifPresentOrElse(
              value -> tag.set(Envelope.DataComponents.ADDRESS_TAG_ADDRESS, value),
              () -> tag.remove(Envelope.DataComponents.ADDRESS_TAG_ADDRESS));
    }

    // -- Events

    protected void addressTextChanged(String text) {
        String addressId = text.trim();
        matchedKnownAddress = knownAddresses.byName(addressId);
        updateItem();

        suggestions.update();
    }

    protected boolean confirm() {
        if (!isCurrentIdSameAsExistingAddress()) {
            Minecrft.get().getSoundManager().play(SimpleSoundInstance.forUI(Envelope.SoundEvents.UI_WRITE.get(), 1f));
            int slot = this.hand == InteractionHand.MAIN_HAND ? Minecrft.player().getInventory().getSelectedSlot() : Inventory.SLOT_OFFHAND;
            new ServerboundAddressTagApplyPacket(slot, getOrCreateAddressFromCurrentValue()).sendToServer();
        }
        close();
        return true;
    }

    @Override
    public void resize(int width, int height) {
        // Prevent contents reset when window is resized
        String text = addressBox.getValue();
        int cursorPosition = addressBox.getCursorPosition();
        super.resize(width, height);
        addressBox.setValue(text);
        addressBox.setCursorPosition(cursorPosition);
        suggestions.update();
    }

    protected void close() {
        onClose();
    }

    // -- Render

    @Override
    public void extractRenderState(@NotNull GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(guiGraphics, mouseX, mouseY, partialTick);

        guiGraphics.pose().pushMatrix();
        suggestions.extractRenderState(guiGraphics, mouseX, mouseY, partialTick);
        guiGraphics.pose().popMatrix();

        renderLabels(guiGraphics);
        renderAddressIcon(guiGraphics, mouseX, mouseY, partialTick);
        renderTargetPreview(guiGraphics, mouseX, mouseY);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        extractTransparentBackground(guiGraphics);
        guiGraphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
    }

    protected void renderLabels(@NotNull GuiGraphicsExtractor guiGraphics) {
        guiGraphics.text(font, title, titleLabelX, titleLabelY, Colors.GUI_LABEL, false);
    }

    protected void renderAddressIcon(@NotNull GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        Address address = getMatchedKnownAddress().orElse(Address.UNKNOWN);

        int color = !address.equals(Address.UNKNOWN) ? 0xFFFFEAC2 : 0x88FFEAC2;
        guiGraphics.text(font, AddressFormatter.getIcon(address), leftPos + 17, topPos + 21, color, true);

        if (address != Address.UNKNOWN && isHovering(15, 20, 9, 9, mouseX, mouseY)) {
            guiGraphics.setTooltipForNextFrame(font, address.getType().translate(), mouseX, mouseY);
        }
    }

    protected void renderTargetPreview(@NotNull GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY) {
        ItemStack target = getTargetPreview();
        if (target.isEmpty()) {
            return;
        }

        float scale = 2f;
        int size = (int) (16 * scale);

        int x = leftPos - size - 4;
        int y = topPos + (imageHeight - size) / 2;

        guiGraphics.pose().pushMatrix();
        guiGraphics.pose().translate(x + (float) size / 2, y + (float) size / 2);
        guiGraphics.pose().scale(scale, scale);
        guiGraphics.pose().translate(-8, -8);
        guiGraphics.item(target, 0, 0);
        guiGraphics.pose().popMatrix();

        if (isHovering(x - leftPos, y - topPos, size, size, mouseX, mouseY)) {
            guiGraphics.setTooltipForNextFrame(font, target, mouseX, mouseY);
        }
    }

    // -- Input

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        if (suggestions.keyPressed(event)) {
            return true;
        }

        if (keyCode == InputConstants.KEY_ESCAPE) {
            close();
            return true;
        }

        if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
            if (confirm()) {
                Minecrft.get().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f));
            }
            return true;
        }

        if (keyCode == InputConstants.KEY_TAB && currentSuggestion != null) {
            addressBox.setValue(currentSuggestion);
            return true;
        }

        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (suggestions.mouseClicked(event, doubleClick)) {
            return true;
        }

        if (button == InputConstants.MOUSE_BUTTON_RIGHT && addressBox.isMouseOver(mouseX, mouseY)) {
            if (!addressBox.getValue().isEmpty()) {
                addressBox.setValue("");
            }
            return true;
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        suggestions.mouseMoved(mouseX, mouseY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (suggestions.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    // --

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /**
     * Used by mixin to change EditBox suggestion color.
     */
    public int getSuggestionTextColor() {
        return 0x88FFFFFF;
    }

    protected boolean isHovering(int x, int y, int width, int height, int mouseX, int mouseY) {
        return mouseX >= leftPos + x && mouseX < leftPos + x + width
              && mouseY >= topPos + y && mouseY < topPos + y + height;
    }
}