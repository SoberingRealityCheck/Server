package io.github.mortuusars.envelope;

import io.github.mortuusars.envelope.client.item.SealTint;
import io.github.mortuusars.envelope.client.item.PaybackTagDuration;
import io.github.mortuusars.envelope.client.item.HasLetterContent;
import net.minecraft.client.color.item.ItemTintSources;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperties;
import net.minecraft.client.renderer.item.properties.conditional.ConditionalItemModelProperties;
import io.github.mortuusars.envelope.client.gui.tooltip.*;
import io.github.mortuusars.envelope.client.renderer.SealRenderer;
import io.github.mortuusars.envelope.world.inventory.tooltip.SealDieTooltip;
import io.github.mortuusars.envelope.world.item.component.*;
import io.github.mortuusars.envelope.world.item.component.seal.Seal;
import io.github.mortuusars.envelope.world.item.tooltip.MailAddressTagTooltip;
import io.github.mortuusars.mortaar.client.gui.tooltip.Tooltips;

public class EnvelopeClient {
    private static final SealRenderer sealRenderer = new SealRenderer();

    public static void init() {
        ConditionalItemModelProperties.ID_MAPPER.put(Envelope.resource("has_content"), HasLetterContent.MAP_CODEC);
        RangeSelectItemModelProperties.ID_MAPPER.put(Envelope.resource("payback_tag_duration"), PaybackTagDuration.MAP_CODEC);
        ItemTintSources.ID_MAPPER.put(Envelope.resource("seal"), SealTint.MAP_CODEC);

        Tooltips.register(MailAddressTagTooltip.class, mailAddress -> new MailAddressTagTooltipComponent(mailAddress.address()));
        Tooltips.register(PackageContents.class, PackageTooltipComponent::new);
        Tooltips.register(PaybackRequest.class, PaybackRequestTooltipComponent::new);
        Tooltips.register(Seal.class, SealTooltipComponent::new);
        Tooltips.register(SealDieTooltip.class, sealDie -> new SealDieTooltipComponent(sealDie.die()));

    }

    public static SealRenderer getSealRenderer() {
        return sealRenderer;
    }
}
