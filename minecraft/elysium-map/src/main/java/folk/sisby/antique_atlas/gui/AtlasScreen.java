package folk.sisby.antique_atlas.gui;

import net.minecraft.util.ARGB;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import folk.sisby.antique_atlas.AntiqueAtlas;
import folk.sisby.antique_atlas.AntiqueAtlasKeybindings;
import folk.sisby.antique_atlas.MarkerTexture;
import folk.sisby.antique_atlas.TileTexture;
import folk.sisby.antique_atlas.WorldAtlasData;
import folk.sisby.antique_atlas.gui.core.ButtonComponent;
import folk.sisby.antique_atlas.gui.core.CursorComponent;
import folk.sisby.antique_atlas.gui.core.GuiComponent;
import folk.sisby.antique_atlas.gui.core.ScreenState;
import folk.sisby.antique_atlas.gui.core.ScrollBoxComponent;
import folk.sisby.antique_atlas.util.CodecUtil;
import folk.sisby.antique_atlas.util.DrawUtil;
import folk.sisby.surveyor.PlayerSummary;
import folk.sisby.surveyor.client.SurveyorClient;
import folk.sisby.surveyor.landmark.Landmark;
import folk.sisby.surveyor.landmark.WorldLandmarks;
import folk.sisby.surveyor.landmark.component.LandmarkComponentTypes;
import folk.sisby.surveyor.util.RegionPos;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.server.packs.metadata.MetadataSectionType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.text.WordUtils;
import org.joml.Vector2d;
import org.lwjgl.glfw.GLFW;

public class AtlasScreen extends GuiComponent implements AtlasRenderer {
	// Atlas Renderer
	public final int bookWidth;
	public final int bookHeight;
	public final int mapWidth;
	public final int mapHeight;
	public static double mapOffsetX;
	public static double mapOffsetY;
	private final dev.elysium.map.ScrollSteps scrollSteps = new dev.elysium.map.ScrollSteps();
	public static int tilePixels = 16;
	public static int tileChunks = 1;
	private ResourceKey<Level> dim;
	public int mapScale;
	public Player player;
	public WorldAtlasData worldAtlasData;
	public int prevDimScale = 0; // allows tabbing between dims cleanly if you don't manually touch the map in a 0scale dim.

	// Screen Components
	public final BookmarkButton addMarkerBookmark; // Button for placing a marker at current position, local to this Atlas instance.
	public final BookmarkButton deleteMarkerBookmark; // Button for deleting local markers.
	public final BookmarkButton editMarkerBookmark; // Button for changing a marker.
	public final BookmarkButton measureBookmark; // Button for the ruler.
	public final BookmarkButton markerVisibilityBookmark; // Button for showing/hiding all markers.
	public final TextBookmarkButton resetScaleBookmark; // Button for displaying the scale, and setting the scale to 1 chunk / 1 tile / 16px.
	public final BookmarkButton playerBookmark; // Button for restoring player's position at the center of the Atlas.
	public final ScrollBoxComponent markerScrollBox = new ScrollBoxComponent(true, BookmarkButton.HEIGHT + BOOKMARK_SPACING);
	public final ScrollBoxComponent dimensionScrollBox = new ScrollBoxComponent(false, BookmarkButton.WIDTH + BOOKMARK_SPACING);
	public final MarkerModal markerModal = new MarkerModal();
	public final BlinkingMarkerComponent markerCursor = new BlinkingMarkerComponent();
	public final CursorComponent eraser = new CursorComponent();
	public final List<BookmarkButton> markerBookmarks = new CopyOnWriteArrayList<>();
	public final List<BookmarkButton> dimBookmarks = new CopyOnWriteArrayList<>();

	public final dev.elysium.map.MapRuler ruler = new dev.elysium.map.MapRuler();

	// Screen State
	public final ScreenState<AtlasScreen> state = new ScreenState<>((oldState, newState) -> AntiqueAtlas.lastState.switchTo(newState, this));
	public Landmark hoveredLandmark = null;
	private boolean openedByKey;
	public PlayerSummary hoveredFriend = null;
	public ButtonComponent selectedButton = null; // prevents marker being cancelled right after being pressed
	public Integer targetOffsetX, targetOffsetY; // only screen has smooth scrolling
	public boolean isMouseOverMap = false;
	public boolean isDragging = false;
	public final boolean fullscreen;

	protected int sideButtonY = 14;

	public AtlasScreen() {
		fullscreen = AntiqueAtlas.CONFIG.fullscreen;
		if (fullscreen) {
			bookWidth = (int) (Minecraft.getInstance().getWindow().getGuiScaledWidth() * 0.9 - 40);
			bookHeight = (int) (Minecraft.getInstance().getWindow().getGuiScaledHeight() * 0.9 - 10);
		} else {
			bookWidth = DEFAULT_BOOK_WIDTH;
			bookHeight = DEFAULT_BOOK_HEIGHT;
		}
		setSize(bookWidth, bookHeight);
		mapWidth = bookWidth - MAP_BORDER_WIDTH * 2;
		mapHeight = bookHeight - MAP_BORDER_HEIGHT * 2;
		mapScale = calculateMapScale();

		playerBookmark = new BookmarkButton(AntiqueAtlasKeybindings.hint(Component.translatable("gui.antique_atlas.followPlayer"), AntiqueAtlasKeybindings.FOLLOW_PLAYER), AntiqueAtlas.id("textures/gui/player.png"), DyeColor.GRAY.getTextureDiffuseColor(), null, 7, 8, false, false);
		addChild(playerBookmark).offsetGuiCoords(bookWidth - 10, bookHeight - MAP_BORDER_HEIGHT - BookmarkButton.HEIGHT - 10);
		playerBookmark.addListener(b -> {
			selectedButton = playerBookmark;
			clearTargetBookmarks(playerBookmark);
			playerBookmark.setSelected(true);
		});

		addMarkerBookmark = new BookmarkButton(TEXT_ADD_MARKER, ICON_ADD_MARKER, DyeColor.RED.getTextureDiffuseColor(), null, 16, 16, false, false);
		addChild(addMarkerBookmark);
		offsetSideButton(addMarkerBookmark);
		addMarkerBookmark.addListener(button -> {
			if (state.is(PLACING_MARKER)) {
				selectedButton = null;
				state.switchTo(NORMAL, this);
			} else {
				selectedButton = button;
				state.switchTo(PLACING_MARKER, this);

				if (Minecraft.getInstance().hasShiftDown()) markPlayer();
			}
		});
		deleteMarkerBookmark = new BookmarkButton(AntiqueAtlasKeybindings.hint(Component.translatable("gui.antique_atlas.delMarker"), AntiqueAtlasKeybindings.DELETE_MARKER), ICON_DELETE_MARKER, DyeColor.YELLOW.getTextureDiffuseColor(), null, 16, 16, false, false);
		addChild(deleteMarkerBookmark);
		offsetSideButton(deleteMarkerBookmark);
		deleteMarkerBookmark.addListener(button -> {
			if (state.is(DELETING_MARKER)) {
				selectedButton = null;
				state.switchTo(NORMAL, this);
			} else {
				selectedButton = button;
				state.switchTo(DELETING_MARKER, this);
			}
		});
		editMarkerBookmark = new BookmarkButton(AntiqueAtlasKeybindings.hint(Component.translatable("gui.antique_atlas.editMarker"), AntiqueAtlasKeybindings.EDIT_MARKER), ICON_EDIT_MARKER, DyeColor.ORANGE.getTextureDiffuseColor(), null, 16, 16, false, false);
		addChild(editMarkerBookmark);
		offsetSideButton(editMarkerBookmark);
		editMarkerBookmark.addListener(button -> {
			toggle(EDITING_MARKER);
			if (state.is(EDITING_MARKER)) selectedButton = button;
		});
		markerVisibilityBookmark = new BookmarkButton(AntiqueAtlasKeybindings.hint(Component.translatable("gui.antique_atlas.hideMarkers"), AntiqueAtlasKeybindings.HIDE_MARKERS), ICON_HIDE_MARKERS, DyeColor.GREEN.getTextureDiffuseColor(), null, 16, 16, false, false);
		addChild(markerVisibilityBookmark);
		offsetSideButton(markerVisibilityBookmark);
		markerVisibilityBookmark.addListener(button -> {
			selectedButton = null;
			if (state.is(HIDING_MARKERS)) {
				state.switchTo(NORMAL, this);
			} else {
				selectedButton = null;
				state.switchTo(HIDING_MARKERS, this);
			}
		});
		measureBookmark = new BookmarkButton(AntiqueAtlasKeybindings.hint(Component.translatable("gui.antique_atlas.measure"), AntiqueAtlasKeybindings.MEASURE), ICON_MEASURE, DyeColor.LIGHT_BLUE.getTextureDiffuseColor(), null, 16, 16, false, false);
		addChild(measureBookmark);
		offsetSideButton(measureBookmark);
		measureBookmark.addListener(button -> {
			toggle(MEASURING);
			if (state.is(MEASURING)) selectedButton = button;
		});
		resetScaleBookmark = new TextBookmarkButton(AntiqueAtlasKeybindings.hint(Component.translatable("gui.antique_atlas.resetScale"), AntiqueAtlasKeybindings.RESET_ZOOM), Component.nullToEmpty("1c"));
		addChild(resetScaleBookmark);
		offsetSideButton(resetScaleBookmark);
		resetScaleBookmark.addListener(button -> {
			resetZoom();
			resetScaleBookmark.setSelected(false);
		});

		addChild(markerScrollBox).setRelativeCoords(-14, MAP_BORDER_HEIGHT + 8);
		int markersOnScreen = (mapHeight - 20) / ((BookmarkButton.HEIGHT + BOOKMARK_SPACING) - BOOKMARK_SPACING);
		markerScrollBox.getViewport().setSize(BookmarkButton.WIDTH, markersOnScreen * (BookmarkButton.HEIGHT + BOOKMARK_SPACING) - BOOKMARK_SPACING);

		addChild(dimensionScrollBox).setRelativeCoords(MAP_BORDER_WIDTH + 8, mapHeight + MAP_BORDER_HEIGHT + 3);
		int dimsOnScreen = (mapWidth - 20) / ((BookmarkButton.HEIGHT + BOOKMARK_SPACING) - BOOKMARK_SPACING);
		dimensionScrollBox.getViewport().setSize(dimsOnScreen * (BookmarkButton.HEIGHT + BOOKMARK_SPACING) - BOOKMARK_SPACING, BookmarkButton.WIDTH);

		markerModal.addMarkerListener(markerCursor);

		eraser.setTexture(ERASER, 12, 14, 2, 11);

		state.switchTo(AntiqueAtlas.lastState.is(HIDING_MARKERS) ? HIDING_MARKERS : NORMAL, this);

		for (Identifier id : overlays.keySet()) {
			overlays.get(id).onScreenInit(this);
		}
	}


	/** Opens the editor for a new marker where the player stands. */
	private void markPlayer() {
		double dimX = player.getBlockX();
		double dimZ = player.getBlockZ();
		Map<ResourceKey<Level>, Integer> scales = AntiqueAtlas.CONFIG.dimensions.getScales(Minecraft.getInstance().getConnection());
		int newScale = scales.getOrDefault(dim(), 0);
		int oldScale = scales.getOrDefault(player.level().dimension(), 0);
		if (newScale * oldScale == 0) return; // no ratio!
		double mult = newScale / (double) oldScale;
		dimX = mult * dimX;
		dimZ = mult * dimZ;

		markerModal.setMarkerData(SurveyorClient.tryGetSummary(dim), player.level().registryAccess(), Landmark.create(SurveyorClient.getClientUuid(), AntiqueAtlas.id("newmarker"), b -> b.add(LandmarkComponentTypes.POS, player.blockPosition())));
		addChild(markerModal);

		markerCursor.setTexture(markerModal.selectedTexture.id(), markerModal.selectedTexture.textureWidth(), markerModal.selectedTexture.textureHeight());

		addChildBehind(markerModal, markerCursor).setGuiCoords((int) worldXToScreenX(dimX - MARKER_SIZE / 2.0), (int) worldZToScreenY(dimZ - MARKER_SIZE / 2.0));

		// Un-press all keys to prevent player from walking infinitely:
		KeyMapping.releaseAll();

		selectedButton = null;
		state.switchTo(NORMAL, this);

	}

	private boolean canEdit(Landmark landmark) {
		return landmark != null && landmark.contains(LandmarkComponentTypes.POS) && !landmark.owner().equals(WorldLandmarks.GLOBAL) && SurveyorClient.canModify(landmark.owner());
	}

	private void openEditor(Landmark landmark, double mouseX, double mouseY) {
		markerModal.setMarkerData(SurveyorClient.tryGetSummary(dim), player.level().registryAccess(), landmark);
		addChild(markerModal);

		markerCursor.setTexture(markerModal.selectedTexture.id(), MARKER_SIZE, MARKER_SIZE);
		addChildBehind(markerModal, markerCursor).setGuiCoords((int) mouseX - MARKER_SIZE / 2, (int) mouseY - MARKER_SIZE / 2);

		// Un-press all keys to prevent player from walking infinitely:
		KeyMapping.releaseAll();

		state.switchTo(NORMAL, this);
	}

	private void toggle(ScreenState.State<AtlasScreen> mode) {
		selectedButton = null;
		isDragging = false;
		ruler.release();
		state.switchTo(state.is(mode) ? NORMAL : mode, this);
	}

	public int calculateMapScale() {
		return switch (AntiqueAtlas.CONFIG.mapScale) {
			case -2 -> Math.max(1, (int) Math.floor(guiScale() / 2.0));
			case -1 -> Math.max(1, (int) Math.ceil(guiScale() / 2.0));
			case 0 -> (int) guiScale();
			default -> AntiqueAtlas.CONFIG.mapScale;
		};
	}

	public void prepareToOpen() {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0F));

		this.player = Minecraft.getInstance().player;
		this.dim = Minecraft.getInstance().level.dimension();
		boolean tallWorld = dev.elysium.map.CubicWorld.is(Level.OVERWORLD);
		updateAtlasData();
		// The zoom first, because a position is kept in pixels.
		if (tallWorld ? !zoomKept || zoomKeptIn != dim : !AntiqueAtlas.CONFIG.keepZoom) resetZoom();
		zoomKept = tallWorld;
		zoomKeptIn = dim;
		if (!AntiqueAtlas.CONFIG.keepOffset) {
			playerBookmark.setSelected(true);
			setMapPosition(player.getBlockX(), player.getBlockZ());
		}
	}

	@Override
	public void init() {
		super.init();

		setGuiCoords((this.width - bookWidth) / 2, (this.height - bookHeight) / 2);

		updateScaleBookmark();
		updateBookmarkerList();
	}

	public static final MetadataSectionType<DimensionTextureMeta> METADATA = new MetadataSectionType<>("antique_atlas:dimension", DimensionTextureMeta.CODEC);

	public record DimensionTextureMeta(int color, String name) {
		public static final Codec<DimensionTextureMeta> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.STRING.fieldOf("color").xmap(s -> {
				try {
					return Integer.parseUnsignedInt(s.replace("#", ""), 16);
				} catch (NumberFormatException e) {
					return 0xFFFFFF;
				}
			}, i -> "#" + StringUtils.leftPad(Integer.toHexString(i & 0x00_FFFFFF), 6, "0")).forGetter(DimensionTextureMeta::color),
			Codec.STRING.fieldOf("name").forGetter(DimensionTextureMeta::name)
		).apply(instance, DimensionTextureMeta::new));
	}

	public void updateBookmarkerList() {
		dimensionScrollBox.getViewport().removeAllContent();
		dimensionScrollBox.setScrollPos(0);
		dimBookmarks.clear();

		for (ResourceKey<Level> dimension : dim == null ? new ArrayList<ResourceKey<Level>>() : AntiqueAtlas.CONFIG.dimensions.getOrder(Minecraft.getInstance().getConnection())) {
			Identifier iconId = dimension.identifier().withPath("textures/atlas/dimension/%s.png"::formatted);
			Resource icon = Minecraft.getInstance().getResourceManager().getResource(iconId).orElse(null);
			Integer backgroundTint;
			Component name;
			if (icon == null) {
				iconId = ICON_UNKNOWN;
			}
			try {
				DimensionTextureMeta meta = icon.metadata().getSection(METADATA).orElseThrow();
				backgroundTint = meta.color();
				name = Component.translatable(meta.name());
			} catch (NullPointerException | IOException | NoSuchElementException e) {
				name = Component.nullToEmpty(WordUtils.capitalizeFully(dimension.identifier().getPath().replaceAll("[/_-]", " ")));
				backgroundTint = DyeColor.byId(dimension.identifier().toString().hashCode() & 15).getTextureDiffuseColor();
			}
			BookmarkButton bookmark = new BookmarkButton(name, iconId, backgroundTint, null, 16, 16, false, true);
			bookmark.setSelected(dimension.equals(dim));
			bookmark.addListener(button -> {
				List<ResourceKey<Level>> regKeys = AntiqueAtlas.CONFIG.dimensions.getOrder(minecraft.getConnection());
				if (regKeys.contains(dimension) && !dim.equals(dimension)) changeDim(dimension);
			});
			dimBookmarks.add(bookmark);
		}

		final int[] contentX = {0};
		for (BookmarkButton bookmark : dimBookmarks) {
			dimensionScrollBox.getViewport().addContent(bookmark).setRelativeX(contentX[0]);
			contentX[0] += BookmarkButton.HEIGHT + BOOKMARK_SPACING;
		}

		markerScrollBox.getViewport().removeAllContent();
		markerScrollBox.setScrollPos(0);
		markerBookmarks.clear();

		if (worldAtlasData == null) return;

		worldAtlasData.getEditableLandmarks().forEach((landmark, texture) -> {
			BookmarkButton bookmark = new MarkerBookmarkButton(landmark.getOrDefault(LandmarkComponentTypes.NAME, Component.literal(landmark.id().getPath())), texture, landmark.getOrDefault(LandmarkComponentTypes.COLOR, 0xFFFFFF), true, false);

			bookmark.addListener(button -> {
				if (state.is(NORMAL)) {
					clearTargetBookmarks(bookmark);
					setTargetPosition(new ColumnPos(landmark.getOrDefault(LandmarkComponentTypes.POS, BlockPos.ZERO).getX(), landmark.getOrDefault(LandmarkComponentTypes.POS, BlockPos.ZERO).getZ()));
				} else if (state.is(DELETING_MARKER)) {
					if (!worldAtlasData.deleteLandmark(dim, landmark)) return;
					updateBookmarkerList();
					Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 1F, 0.5F));
					if (!Minecraft.getInstance().hasShiftDown()) {
						state.switchTo(NORMAL, this);
					}
				}
			});

			markerBookmarks.add(bookmark);
		});

		final int[] contentY = {0};
		for (BookmarkButton bookmark : markerBookmarks) {
			markerScrollBox.getViewport().addContent(bookmark).setRelativeY(contentY[0]);
			contentY[0] += BookmarkButton.HEIGHT + BOOKMARK_SPACING;
		}
	}

	public void clearTargetBookmarks(BookmarkButton except) {
		if (playerBookmark != except) playerBookmark.setSelected(false);
		for (BookmarkButton bookmark : markerBookmarks) {
			if (bookmark != except) bookmark.setSelected(false);
		}
	}

	public void updateMouse(double mouseX, double mouseY) {
		double relativeMouseX = mouseX - getGuiX();
		double relativeMouseY = mouseY - getGuiY();
		isMouseOverMap = relativeMouseX >= MAP_BORDER_WIDTH && relativeMouseX <= MAP_BORDER_WIDTH + mapWidth && relativeMouseY >= MAP_BORDER_HEIGHT && relativeMouseY <= MAP_BORDER_HEIGHT + mapHeight;
	}

	@Override
	public void mouseMoved(double mouseX, double mouseY) {
		super.mouseMoved(mouseX, mouseY);
		updateMouse(mouseX, mouseY);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		double mouseX = event.x();
		double mouseY = event.y();
		int mouseState = event.button();
		updateMouse(mouseX, mouseY);
		if (markerModal.getParent() != null) {
			return markerModal.mouseClicked(event, doubled);
		}
		if (super.mouseClicked(event, doubled)) return true;
		if (mouseState > GLFW.GLFW_MOUSE_BUTTON_2 && control(k -> k.matchesMouse(event))) return true; // Left and right belong to the map itself.

		// The ruler: in its own mode, or with shift held. Other buttons still move the map.
		if (isMouseOverMap && mouseState == GLFW.GLFW_MOUSE_BUTTON_1 && (state.is(MEASURING) || (state.is(NORMAL) || state.is(HIDING_MARKERS)) && Minecraft.getInstance().hasShiftDown())) {
			ruler.start(pointX(mouseX), pointZ(mouseY));
			return true;
		}
		if (!state.is(MEASURING)) ruler.clear();

		// If clicked on the map, start dragging
		if (state.is(NORMAL) && canEdit(hoveredLandmark) && mouseState == GLFW.GLFW_MOUSE_BUTTON_2) {
			openEditor(hoveredLandmark, mouseX, mouseY);
			return true;
		} else if (!state.is(NORMAL) && !state.is(HIDING_MARKERS) && !state.is(MEASURING)) {
			if (state.is(PLACING_MARKER) && isMouseOverMap && mouseState == GLFW.GLFW_MOUSE_BUTTON_1) {
				openEditor(Landmark.create(SurveyorClient.getClientUuid(), AntiqueAtlas.id("newmarker"), b -> b.add(LandmarkComponentTypes.POS, new BlockPos(screenXToWorldX(mouseX), 0, screenYToWorldZ(mouseY)))), mouseX, mouseY);
				return true;
			} else if (state.is(EDITING_MARKER) && canEdit(hoveredLandmark) && isMouseOverMap && mouseState == GLFW.GLFW_MOUSE_BUTTON_1) {
				openEditor(hoveredLandmark, mouseX, mouseY);
				return true;
			} else if (state.is(DELETING_MARKER) && hoveredLandmark != null && isMouseOverMap && mouseState == GLFW.GLFW_MOUSE_BUTTON_1) {
				if (worldAtlasData.deleteLandmark(dim, hoveredLandmark)) {
					updateBookmarkerList();
					Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 1F, 0.5F));
				}
			}
			if (!Minecraft.getInstance().hasShiftDown() || !state.is(DELETING_MARKER)) {
				state.switchTo(NORMAL, this);
			}
		} else if (isMouseOverMap && selectedButton == null) {
			isDragging = true;
			return true;
		}

		return false;
	}

	/** The place under the mouse, kept on the page, to a fraction of a block. */
	private double pointX(double mouseX) {
		double x = Math.max(getGuiX() + MAP_BORDER_WIDTH, Math.min(getGuiX() + MAP_BORDER_WIDTH + mapWidth, mouseX));
		return (x - worldXToScreenX(0)) / getPixelsPerBlock();
	}

	private double pointZ(double mouseY) {
		double y = Math.max(getGuiY() + MAP_BORDER_HEIGHT, Math.min(getGuiY() + MAP_BORDER_HEIGHT + mapHeight, mouseY));
		return (y - worldZToScreenY(0)) / getPixelsPerBlock();
	}

	private void changeDim(ResourceKey<Level> newDim) {
		ruler.clear();
		Map<ResourceKey<Level>, Integer> scales = AntiqueAtlas.CONFIG.dimensions.getScales(Minecraft.getInstance().getConnection());
		int newScale = scales.getOrDefault(newDim, 0);
		int oldScale = scales.getOrDefault(this.dim, 0);
		int newPrevDimScale = 0;
		if (oldScale == 0 && prevDimScale != 0) {
			oldScale = prevDimScale;
		} else if (newScale == 0) {
			newPrevDimScale = oldScale;
		}
		dim = newDim;
		if (newScale * oldScale > 0) {
			double mult = newScale / (double) oldScale;
			mapOffsetX = mult * mapOffsetX;
			mapOffsetY = mult * mapOffsetY;
			if (newScale < oldScale) {
				while (zoomIn(false, (16 << AntiqueAtlas.CONFIG.maxTilePixels))) {
					oldScale /= 2;
					if ((newScale / (double) oldScale) >= 1) break;
				}
			} else if (oldScale < newScale) {
				while (zoomOut(false, (1 << AntiqueAtlas.CONFIG.widestTile))) {
					oldScale *= 2;
					if ((newScale / (double) oldScale) <= 1) break;
				}
			}
		}
		if (newPrevDimScale != 0) prevDimScale = newPrevDimScale;
		minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.1F));
		updateAtlasData();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		openedByKey = false;
		if (markerModal.getParent() != null) { // The keys are for writing the marker's name.
			switch (event.key()) {
				case GLFW.GLFW_KEY_ESCAPE -> markerModal.btnCancel.onPress(event);
				case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> markerModal.btnDone.onPress(event);
				default -> {
					return super.keyPressed(event);
				}
			}
			return true;
		}
		if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
			onClose();
			return true;
		}
		if (control(k -> k.matches(event))) {
			openedByKey = markerModal.getParent() != null;
			return true;
		}
		switch (event.key()) { // The number pad works too, whatever the keys are set to.
			case GLFW.GLFW_KEY_KP_ADD -> zoomIn(true, (16 << AntiqueAtlas.CONFIG.maxTilePixels));
			case GLFW.GLFW_KEY_KP_SUBTRACT -> zoomOut(true, (1 << AntiqueAtlas.CONFIG.widestTile));
			default -> {
				return super.keyPressed(event);
			}
		}
		return true;
	}

	/** The letter of the key that opened the marker's page is not the start of its name. */
	@Override
	public boolean charTyped(net.minecraft.client.input.CharacterEvent event) {
		if (!openedByKey) return super.charTyped(event);
		openedByKey = false;
		return true;
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		openedByKey = false;
		return super.keyReleased(event);
	}

	/** Does what the pressed key or mouse button is set to do. False if it is set to nothing here. */
	private boolean control(Predicate<KeyMapping> pressed) {
		if (pressed.test(AntiqueAtlasKeybindings.ATLAS_KEYMAPPING)) onClose();
		else if (pressed.test(AntiqueAtlasKeybindings.NORTH)) navigateMap(0, NAVIGATE_STEP);
		else if (pressed.test(AntiqueAtlasKeybindings.SOUTH)) navigateMap(0, -NAVIGATE_STEP);
		else if (pressed.test(AntiqueAtlasKeybindings.WEST)) navigateMap(NAVIGATE_STEP, 0);
		else if (pressed.test(AntiqueAtlasKeybindings.EAST)) navigateMap(-NAVIGATE_STEP, 0);
		else if (pressed.test(AntiqueAtlasKeybindings.ZOOM_IN)) zoomIn(true, (16 << AntiqueAtlas.CONFIG.maxTilePixels));
		else if (pressed.test(AntiqueAtlasKeybindings.ZOOM_OUT)) zoomOut(true, (1 << AntiqueAtlas.CONFIG.widestTile));
		else if (pressed.test(AntiqueAtlasKeybindings.NEXT_DIMENSION)) {
			List<ResourceKey<Level>> regKeys = AntiqueAtlas.CONFIG.dimensions.getOrder(minecraft.getConnection());
			if (regKeys.contains(dim)) changeDim(regKeys.get((regKeys.size() + regKeys.indexOf(dim) + 1) % regKeys.size()));
		} else if (pressed.test(AntiqueAtlasKeybindings.ADD_MARKER)) {
			if (Minecraft.getInstance().hasShiftDown()) markPlayer();
			else toggle(PLACING_MARKER);
		} else if (pressed.test(AntiqueAtlasKeybindings.DELETE_MARKER)) toggle(DELETING_MARKER);
		else if (pressed.test(AntiqueAtlasKeybindings.EDIT_MARKER)) {
			// The marker under the cursor, or else the next one clicked
			if (canEdit(hoveredLandmark)) openEditor(hoveredLandmark, getMouseX(), getMouseY());
			else toggle(EDITING_MARKER);
		} else if (pressed.test(AntiqueAtlasKeybindings.MEASURE)) toggle(MEASURING);
		else if (pressed.test(AntiqueAtlasKeybindings.HIDE_MARKERS)) toggle(HIDING_MARKERS);
		else if (pressed.test(AntiqueAtlasKeybindings.FOLLOW_PLAYER)) {
			clearTargetBookmarks(playerBookmark);
			playerBookmark.setSelected(true);
		} else if (pressed.test(AntiqueAtlasKeybindings.RESET_ZOOM)) resetZoom();
		else return false;
		return true;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double dx, double dy) {
		updateMouse(mouseX, mouseY);
		if (super.mouseScrolled(mouseX, mouseY, dx, dy)) return true;
		if (markerModal.getParent() == null && dy != 0) {
			int direction = scrollSteps.step(dy, System.currentTimeMillis());
			if (direction == 0) return true;
			if ((direction > 0 ? zoomIn(true, (16 << AntiqueAtlas.CONFIG.maxTilePixels)) : zoomOut(true, 1 << AntiqueAtlas.CONFIG.widestTile)) && (isMouseOverMap || isDragging)) { // Keep mouse over the same block.
				double xOffset = (getGuiX() + MAP_BORDER_WIDTH + (double) mapWidth / 2 - mouseX) * direction;
				double yOffset = (getGuiY() + MAP_BORDER_HEIGHT + (double) mapHeight / 2 - mouseY) * direction;
				if (Math.abs(xOffset) > 5 || Math.abs(yOffset) > 5) { // Stay centered if mouse is roughly in the center (e.g. on a centered player pin)
					mapOffsetX += xOffset / (direction < 0 ? 2.0 : 1.0);
					mapOffsetY += yOffset / (direction < 0 ? 2.0 : 1.0);
					clearTargetBookmarks(null);
				}
			}
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		boolean result = false;
		if (event.button() != -1) {
			result = selectedButton != null || isDragging || ruler.isPulling();
			ruler.release();
			selectedButton = null;
			isDragging = false;
		}
		return super.mouseReleased(event) || result;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
		boolean result = false;
		if (ruler.isPulling()) {
			ruler.pull(pointX(event.x()), pointZ(event.y()));
			return true;
		}
		if (isDragging) {
			prevDimScale = 0;
			clearTargetBookmarks(null);
			mapOffsetX += deltaX;
			mapOffsetY += deltaY;
			result = true;
		}
		return super.mouseDragged(event, deltaX, deltaY) || result;
	}

	@Override
	public void tick() {
		super.tick();
		if (player == null) return;

		double dimX = player.getBlockX();
		double dimZ = player.getBlockZ();
		Map<ResourceKey<Level>, Integer> scales = AntiqueAtlas.CONFIG.dimensions.getScales(Minecraft.getInstance().getConnection());
		int newScale = scales.getOrDefault(dim(), 0);
		int oldScale = scales.getOrDefault(player.level().dimension(), 0);
		if (newScale * oldScale > 0) {
			double mult = newScale / (double) oldScale;
			dimX = mult * dimX;
			dimZ = mult * dimZ;
			if (playerBookmark.isSelected() && (mapOffsetX != -dimX * getPixelsPerBlock() || mapOffsetY != -dimZ * getPixelsPerBlock())) {
				// Far away, as after a teleport or a change of dimension, scrolling there would take minutes.
				if (Math.abs(-dimX * getPixelsPerBlock() - mapOffsetX) > mapWidth || Math.abs(-dimZ * getPixelsPerBlock() - mapOffsetY) > mapHeight) {
					setMapPosition((int) dimX, (int) dimZ);
					targetOffsetX = targetOffsetY = null;
				} else {
					setTargetPosition(new ColumnPos((int) dimX, (int) dimZ));
				}
			}
		}

		if (targetOffsetX != null) {
			if (Math.abs(getTargetPositionX() - mapOffsetX) > NAVIGATE_STEP) {
				softNavigateMap(getTargetPositionX() > mapOffsetX ? NAVIGATE_STEP : -NAVIGATE_STEP, 0);
			} else {
				mapOffsetX = getTargetPositionX();
				targetOffsetX = null;
			}
		}

		if (targetOffsetY != null) {
			if (Math.abs(getTargetPositionY() - mapOffsetY) > NAVIGATE_STEP) {
				softNavigateMap(0, getTargetPositionY() > mapOffsetY ? NAVIGATE_STEP : -NAVIGATE_STEP);
			} else {
				mapOffsetY = getTargetPositionY();
				targetOffsetY = null;
			}
		}
	}

	public void updateAtlasData() {
		worldAtlasData = WorldAtlasData.getOrCreate(dim);
		updateBookmarkerList();
		updateScaleBookmark();
	}

	private dev.elysium.map.PlaceNames.Place placeAt(int x, int z) {
		return dim == Level.OVERWORLD ? worldAtlasData.surface().placeAt(x, z) : worldAtlasData.places().at(x >> 4, z >> 4);
	}

	public void navigateMap(int dx, int dy) {
		mapOffsetX += dx;
		mapOffsetY += dy;
		clearTargetBookmarks(null);
	}

	public void softNavigateMap(int dx, int dy) {
		mapOffsetX += dx;
		mapOffsetY += dy;
	}

	public void setMapPosition(int x, int z) {
		mapOffsetX = -x * getPixelsPerBlock();
		mapOffsetY = -z * getPixelsPerBlock();
	}

	public void setTargetPosition(ColumnPos pos) {
		targetOffsetX = pos.x();
		targetOffsetY = pos.z();
	}

	public double getTargetPositionX() {
		return -targetOffsetX * getPixelsPerBlock();
	}

	public double getTargetPositionY() {
		return -targetOffsetY * getPixelsPerBlock();
	}

	public void updateScaleBookmark() {
		int tileSizeBlocks = (tileChunks * 16 * 16) / tilePixels;
		int defaultTileSizeBlocks = 16;
		int rulerSizeBlocks = (int) (tileSizeBlocks / getEffectiveScale());
		boolean metres = dev.elysium.map.CubicWorld.is(Level.OVERWORLD) && dim == Level.OVERWORLD;
		resetScaleBookmark.setLabel(Component.literal(
			metres ? rulerSizeBlocks < 1000 ? "%dm".formatted(rulerSizeBlocks) : "%dkm".formatted(Math.round(rulerSizeBlocks / 1000.0)) : rulerSizeBlocks == 16 | rulerSizeBlocks >= 32 ? "%dc".formatted(rulerSizeBlocks / 16) : "%db".formatted(rulerSizeBlocks)).withStyle(
			tileSizeBlocks < defaultTileSizeBlocks ? ChatFormatting.DARK_RED : tileSizeBlocks == defaultTileSizeBlocks ? ChatFormatting.BLACK : ChatFormatting.DARK_BLUE
		));
	}

	public boolean zoomIn(boolean playSound, int maxTilePixels) {
		prevDimScale = 0;
		if (tileChunks == 1) {
			if (tilePixels >= maxTilePixels) return false;
			tilePixels <<= 1;
			if (playSound) Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.SPYGLASS_USE, 1.0F));
		} else {
			tileChunks >>= 1;
			if (playSound) Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0F));
		}
		mapOffsetX *= 2;
		mapOffsetY *= 2;
		updateScaleBookmark();
		return true;
	}

	public boolean zoomOut(boolean playSound, int maxTileChunks) {
		prevDimScale = 0;
		if (tilePixels == 16) {
			if (tileChunks >= maxTileChunks) return false;
			tileChunks <<= 1;
			if (playSound) Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0F));
		} else {
			tilePixels >>= 1;
			if (playSound) Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.SPYGLASS_USE, 1.0F));
		}
		mapOffsetX /= 2;
		mapOffsetY /= 2;
		updateScaleBookmark();
		return true;
	}

	/** Chunks to a tile when the map of a world one block to the metre is first opened: about 25 km across the page. */
	private static final int OPENING_TILE = 32;
	/** Whether such a world's zoom is one the player left it at. */
	private static boolean zoomKept;
	/** Where that was: 200 blocks of the overworld are one of the Nether's, so a zoom for one is no use in the other. */
	private static ResourceKey<Level> zoomKeptIn;
	/** The same for the Nether: about 1,200 blocks across the page. */
	private static final int OPENING_TILE_NETHER = 4;

	/** Forgets the zoom, on leaving a world. */
	public static void forgetZoom() {
		zoomKept = false;
	}

	@SuppressWarnings("StatementWithEmptyBody")
	public void resetZoom() {
		if (dim != Level.END && dev.elysium.map.CubicWorld.is(Level.OVERWORLD)) {
			int opening = dim == Level.NETHER ? OPENING_TILE_NETHER : OPENING_TILE;
			while (tileChunks > opening) zoomIn(false, 16);
			while (tileChunks < opening) zoomOut(false, opening);
			return;
		}
		if (zoomIn(true, 8)) {
			while (zoomIn(false, 8)) ;
		} else if (zoomOut(true, 1)) {
			while (zoomOut(false, 1)) ;
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float partialTick) {
		int trueMouseX = mouseX;
		int trueMouseY = mouseY;
		if (markerModal.getParent() != null) {
			mouseX = -100;
			mouseY = -100;
		}
		mapScale = calculateMapScale();

		if (fullscreen) {
			int left_width = bookWidth / 2 - 15;
			context.blitSprite(RenderPipelines.GUI_TEXTURED, BOOK_FULLSCREEN, getGuiX(), getGuiY(), left_width, bookHeight);
			context.blitSprite(RenderPipelines.GUI_TEXTURED, BOOK_FULLSCREEN_M, getGuiX() + left_width, getGuiY(), 29, bookHeight);
			context.blitSprite(RenderPipelines.GUI_TEXTURED, BOOK_FULLSCREEN_R, getGuiX() + left_width + 29, getGuiY(), left_width + 1, bookHeight);
		} else {
			DrawUtil.texture(context, BOOK, getGuiX(), getGuiY(), 0, 0, bookWidth, bookHeight, bookWidth, bookHeight);
		}

		if (worldAtlasData == null) return;

		context.enableScissor(getGuiX() + MAP_BORDER_WIDTH, getGuiY() + MAP_BORDER_HEIGHT, getGuiX() + MAP_BORDER_WIDTH + mapWidth, getGuiY() + MAP_BORDER_HEIGHT + mapHeight);

		renderTiles(context, state.is(DELETING_MARKER) ? 0.5f : 1.0f);
		dev.elysium.map.PlaceLabels.render(this, context, font);

		// Overlay the frame so that edges of the map are smooth:
		if (fullscreen) {
			int left_width = bookWidth / 2 - 15;
			context.blitSprite(RenderPipelines.GUI_TEXTURED, BOOK_FRAME_FULLSCREEN, getGuiX(), getGuiY(), left_width, bookHeight);
			context.blitSprite(RenderPipelines.GUI_TEXTURED, BOOK_FRAME_FULLSCREEN_M, getGuiX() + left_width, getGuiY(), 29, bookHeight);
			context.blitSprite(RenderPipelines.GUI_TEXTURED, BOOK_FRAME_FULLSCREEN_R, getGuiX() + left_width + 29, getGuiY(), left_width + 1, bookHeight);
		} else {
			DrawUtil.texture(context, BOOK_FRAME, getGuiX(), getGuiY(), 0, 0, bookWidth, bookHeight, bookWidth, bookHeight);
		}
		context.pose().pushMatrix();
		context.pose().translate(getGuiX(), getGuiY());
		// Marks shrink as the map zooms out, to half their size at 128 chunks a tile.
		float markerScale = getEffectiveScale() * (tilePixels / 16.0F) * Math.max(0.5F, 1 - (31 - Integer.numberOfLeadingZeros(tileChunks)) / 14.0F);

		Map<UUID, PlayerSummary> friends = AntiqueAtlas.getOrderedFriends();

		for (Identifier id : overlays.keySet()) {
			overlays.get(id).onScreenRender(new AtlasOverlay.RenderContext(this, context, mouseX, mouseY, markerScale, friends));
		}

		hoveredLandmark = null;
		hoveredFriend = null;
		if (!state.is(HIDING_MARKERS)) {
			if (isMouseOverMap) {
				double bestDistance = Double.MAX_VALUE;
				for (Map.Entry<Landmark, MarkerTexture> entry : worldAtlasData.getAllMarkers(tileChunks).entrySet()) {
					Landmark landmark = entry.getKey();
					MarkerTexture texture = entry.getValue();
					BlockPos pos = landmark.get(LandmarkComponentTypes.POS);
					if (pos == null) {
						Set<ChunkPos> chunks = RegionPos.regionsToChunks(landmark.getOrDefault(LandmarkComponentTypes.CHUNKS, new HashMap<>()));
						for (ChunkPos chunk : chunks) {
							double screenX = worldXToScreenX(chunk.getMinBlockX());
							double screenEndX = worldXToScreenX(chunk.getMinBlockX() + 16);
							double screenY = worldZToScreenY(chunk.getMinBlockZ());
							double screenEndY = worldZToScreenY(chunk.getMinBlockZ() + 16);
							boolean isInside = mouseX >= screenX && mouseX < screenEndX && mouseY >= screenY && mouseY < screenEndY;
							if (isInside && 10 < bestDistance) {
								hoveredLandmark = landmark;
								bestDistance = 10;
							}
						}
					} else {
						double markerX = worldXToScreenX(pos.getX());
						double markerY = worldZToScreenY(pos.getZ());
						Vector2d markerCenter = texture.getCenter(tileChunks);
						double squaredDistance = Vector2d.distanceSquared(markerX + markerScale * markerCenter.x, markerY + markerScale * markerCenter.y, mouseX, mouseY);
						if (squaredDistance < bestDistance && squaredDistance < (texture.getSquaredSize(tileChunks) * markerScale * markerScale) / 4.0) {
							bestDistance = squaredDistance;
							hoveredLandmark = landmark;
						}
					}
				}
				for (Map.Entry<UUID, PlayerSummary> entry : friends.entrySet()) {
					UUID uuid = entry.getKey();
					PlayerSummary friend = entry.getValue();

					boolean self = uuid.equals(SurveyorClient.getClientUuid());
					boolean inDim = friend.dimension().equals(dim);
					if (!self && !inDim) continue;
					double dimX = friend.pos().x();
					double dimZ = friend.pos().z();

					if (!dim.equals(friend.dimension())) {
						Map<ResourceKey<Level>, Integer> scales = AntiqueAtlas.CONFIG.dimensions.getScales(Minecraft.getInstance().getConnection());
						int newScale = scales.getOrDefault(dim(), 0);
						int oldScale = scales.getOrDefault(friend.dimension(), 0);
						if (newScale * oldScale == 0) continue; // no ratio!
						double mult = newScale / (double) oldScale;
						dimX = mult * dimX;
						dimZ = mult * dimZ;
					}

					double markerX = worldXToScreenX(dimX);
					double markerY = worldZToScreenY(dimZ);
					double squaredDistance = Vector2d.distanceSquared(markerX, markerY, mouseX, mouseY);
					if (squaredDistance > 0 && squaredDistance < bestDistance && squaredDistance < (PLAYER_ICON_HEIGHT * PLAYER_ICON_WIDTH * 1.5) / 4.0) {
						bestDistance = squaredDistance;
						hoveredFriend = friend;
						hoveredLandmark = null;
					}
				}
			}
			worldAtlasData.getAllMarkers(tileChunks).forEach((landmark, texture) -> {
				boolean hovering = hoveredLandmark == landmark && markerModal.getParent() == null;
				boolean editable = !landmark.owner().equals(WorldLandmarks.GLOBAL) && SurveyorClient.canModify(landmark.owner());
				BiFunction<Double, Double, Float> alpha = (x, y) -> state.is(PLACING_MARKER) || (state.is(DELETING_MARKER) && !editable) || (hovering && x <= MAP_BORDER_WIDTH || x >= mapWidth + MAP_BORDER_WIDTH || y <= MAP_BORDER_HEIGHT || y >= mapHeight + MAP_BORDER_HEIGHT) ? 0.5f : 1.0f;
				if (!worldAtlasData.isSketched(landmark)) renderMarker(context, landmark, texture, alpha, editable, hovering, markerScale);
			});
		}

		context.pose().popMatrix();
		ruler.render(this, context, font);

		context.disableScissor();

		if (fullscreen) {
			int left_width = bookWidth / 2 - 15;
			context.blitSprite(RenderPipelines.GUI_TEXTURED, BOOK_FRAME_NARROW_FULLSCREEN, getGuiX(), getGuiY(), left_width, bookHeight);
			context.blitSprite(RenderPipelines.GUI_TEXTURED, BOOK_FRAME_NARROW_FULLSCREEN_M, getGuiX() + left_width, getGuiY(), 29, bookHeight);
			context.blitSprite(RenderPipelines.GUI_TEXTURED, BOOK_FRAME_NARROW_FULLSCREEN_R, getGuiX() + left_width + 29, getGuiY(), left_width + 1, bookHeight);
		} else {
			DrawUtil.texture(context, BOOK_FRAME_NARROW, getGuiX(), getGuiY(), 0, 0, bookWidth, bookHeight, bookWidth, bookHeight);
		}

		markerScrollBox.getViewport().setClipped(state.is(HIDING_MARKERS));

		context.pose().pushMatrix();
		context.pose().translate(getGuiX(), getGuiY());
		friends.forEach((uuid, friend) -> {
			boolean self = uuid.equals(SurveyorClient.getClientUuid());
			boolean inDim = friend.dimension().equals(dim);
			if (!self && !inDim) return;
			boolean hovering = hoveredFriend == friend && markerModal.getParent() == null;
			if (state.is(HIDING_MARKERS) && (!playerBookmark.isSelected() || !self)) return;
			renderPlayer(context, friend, getEffectiveScale(), state.is(PLACING_MARKER) ? 0.5F : 1.0F, hovering, self);
		});
		context.pose().popMatrix();

		if (state.is(PLACING_MARKER)) {
			DrawUtil.texture(context, markerModal.selectedTexture.id(), mouseX + markerModal.selectedTexture.offsetX(), mouseY + markerModal.selectedTexture.offsetY(), 0, 0, markerModal.selectedTexture.textureWidth(), markerModal.selectedTexture.textureHeight(), markerModal.selectedTexture.textureWidth(), markerModal.selectedTexture.textureHeight(), ARGB.white(0.5f));
		}

		addMarkerBookmark.setTitle(AntiqueAtlasKeybindings.hint(Minecraft.getInstance().hasShiftDown() ? TEXT_ADD_MARKER_HERE : TEXT_ADD_MARKER, AntiqueAtlasKeybindings.ADD_MARKER));

		if (worldAtlasData.isLoading()) {
			context.text(font, Component.literal("...").withStyle(ChatFormatting.GRAY), getGuiX() + MAP_BORDER_WIDTH + mapWidth - 10, getGuiY() + MAP_BORDER_HEIGHT + mapHeight - 10, 0xFFFFFFFF, true);
		}

		// The running head of the page: the place under the cursor, or else where the player stands.
		if (markerModal.getParent() == null) {
			dev.elysium.map.PlaceNames.Place place = isMouseOverMap
				? placeAt(screenXToWorldX(mouseX), screenYToWorldZ(mouseY))
				: dim.equals(player.level().dimension()) ? placeAt(player.getBlockX(), player.getBlockZ()) : null;
			float height = dim != Level.OVERWORLD ? Float.NaN : isMouseOverMap
				? worldAtlasData.surface().heightAt(screenXToWorldX(mouseX), screenYToWorldZ(mouseY))
				: dim.equals(player.level().dimension()) ? worldAtlasData.surface().heightAt(player.getBlockX(), player.getBlockZ()) : Float.NaN;
			if (!Minecraft.getInstance().hasAltDown() && (place != null || !Float.isNaN(height))) {
				net.minecraft.network.chat.MutableComponent head = Component.literal(place == null ? "" : place.name);
				if (!Float.isNaN(height)) head.append(Component.literal((place == null ? "" : "  ") + "Y " + Math.round(height)).withColor(0xCDB488));
				context.centeredText(font, head, getGuiX() + bookWidth / 2, getGuiY() - 11, 0xFFF2E2BC);
			}
		}

		if (Minecraft.getInstance().hasAltDown() && !isDragging && isMouseOverMap && markerModal.getParent() == null) {
			int x = screenXToWorldX((int) getMouseX());
			int z = screenYToWorldZ((int) getMouseY());
			ChunkPos pos = ChunkPos.containing(new BlockPos(x, 0, z));
			context.text(font, Component.literal("%d,%d (%d,%d)".formatted(pos.x(), pos.z(), x, z)), getGuiX(), getGuiY() - 12, 0xFFFFFFFF, true);
			if (hoveredLandmark != null) {
				MarkerTexture texture = worldAtlasData.getMarkerTexture(hoveredLandmark);
				context.text(font, Component.literal(hoveredLandmark.id().toString()), getGuiX() + bookWidth - font.width(Component.literal(hoveredLandmark.id().toString())), getGuiY() - 12, 0xFFFFFFFF, true);
				if (texture != null) context.text(font, Component.literal(texture.displayId()), getGuiX() + bookWidth - font.width(Component.literal(texture.displayId())), getGuiY() + bookHeight, 0xFFFFFFFF, true);
			} else {
				TileTexture texture = worldAtlasData.getTile(pos);
				Identifier providerId = worldAtlasData.getProvider(pos);
				String predicate = worldAtlasData.getTilePredicate(pos);
				if (texture != null) {
					if (predicate != null) context.text(font, Component.literal(predicate), getGuiX() + bookWidth - font.width(Component.literal(predicate)), getGuiY() - 12, 0xFFFFFFFF, true);
					if (providerId != null) context.text(font, Component.literal(providerId.toString()), getGuiX(), getGuiY() + bookHeight + 14, 0xFFFFFFFF, true);
					context.text(font, Component.literal(texture.displayId()), getGuiX() + bookWidth - font.width(Component.literal(texture.displayId())), getGuiY() + bookHeight, 0xFFFFFFFF, true);
				}
			}
		}

		if (markerModal.getParent() != null) {
			markerModal.setClipped(true);
			super.extractRenderState(context, mouseX, mouseY, partialTick);
			markerModal.setClipped(false);
			markerModal.extractRenderState(context, trueMouseX, trueMouseY, partialTick);
		} else {
			super.extractRenderState(context, mouseX, mouseY, partialTick);
		}

		if (hoveredLandmark != null) {
			Component name = hoveredLandmark.get(LandmarkComponentTypes.NAME);
			if (name != null && !name.getString().isEmpty()) {
				context.setComponentTooltipForNextFrame(font, Stream.concat(Stream.of(name), hoveredLandmark.getOrDefault(LandmarkComponentTypes.LORE, new ArrayList<Component>()).stream().map(t -> t.copy().withStyle(ChatFormatting.GRAY))).toList(), mouseX, mouseY);
			}
		} else if (hoveredFriend != null) {
			boolean self = hoveredFriend.username().equals(Minecraft.getInstance().player.getGameProfile().name());
			boolean inDim = hoveredFriend.dimension().equals(dim);
			if (self && inDim) return;
			context.setTooltipForNextFrame(font, (self ? Component.translatable("gui.antique_atlas.followPlayer") : Component.literal(hoveredFriend.username())).withStyle(hoveredFriend.online() ? (self ? ChatFormatting.WHITE : ChatFormatting.LIGHT_PURPLE) : ChatFormatting.GRAY), mouseX, mouseY);
		}
	}

	@Override
	public double guiScale() {
		return Minecraft.getInstance().getWindow().getGuiScale();
	}

	@Override
	public ResourceKey<Level> dim() {
		return dim;
	}

	@Override
	public void onClose() {
		super.onClose();
		markerModal.closeChild();
		removeChild(markerCursor);
	}

	@Override
	public void onChildClosed(GuiComponent child) {
		if (child.equals(markerModal)) {
			removeChild(markerCursor);
		}
	}

	float getEffectiveScale() {
		return (float) (mapScale() / guiScale());
	}

	@Override
	public double getPixelsPerBlock() {
		return (double) getEffectiveScale() * ((double) tilePixels()) / ((double) tileChunks() * 16.0);
	}

	@Override
	public int bookX() {
		return getGuiX();
	}

	@Override
	public int bookY() {
		return getGuiY();
	}

	@Override
	public int bookHeight() {
		return bookHeight;
	}

	@Override
	public int mapWidth() {
		return mapWidth;
	}

	@Override
	public int mapHeight() {
		return mapHeight;
	}

	@Override
	public double mapOffsetX() {
		return mapOffsetX;
	}

	@Override
	public double mapOffsetY() {
		return mapOffsetY;
	}

	@Override
	public int mapScale() {
		return mapScale;
	}

	@Override
	public int tilePixels() {
		return tilePixels;
	}

	@Override
	public int tileChunks() {
		return tileChunks;
	}

	@Override
	public Player player() {
		return player;
	}

	@Override
	public int bookWidth() {
		return bookWidth;
	}

	@Override
	public WorldAtlasData worldAtlasData() {
		return worldAtlasData;
	}

	public void offsetSideButton(GuiComponent component) {
		component.offsetGuiCoords(bookWidth - 10, sideButtonY);
		sideButtonY += component.getHeight() + 1;
	}
}
