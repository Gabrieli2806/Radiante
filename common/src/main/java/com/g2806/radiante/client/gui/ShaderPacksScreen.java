package com.g2806.radiante.client.gui;

import com.g2806.radiante.client.RadianteClient;
import com.g2806.radiante.client.pipeline.Pipeline;
import com.g2806.radiante.client.pipeline.PipelineShaderPack;
import com.g2806.radiante.client.pipeline.ShaderPackInfo;
import com.g2806.radiante.client.pipeline.ShaderPackLibrary;
import com.g2806.radiante.client.pipeline.ShaderPackLibrary.Entry;
import com.g2806.radiante.compat.VersionCompat;
import com.g2806.radiante.platform.RadiantePlatform;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Lists the built-in Radiante PT and the shader packs in {@code radiante/shaderpacks/} (see
 * {@link ShaderPackLibrary}), and switches the pipeline to the one chosen: the pipeline is rebuilt as for any other
 * setting that changes shaders ({@link BackgroundRebuild}), and {@link ShaderPackTrial} watches the new pack until it
 * runs, going back to the built-in one when it fails. What the renderer said then (the compiler's messages, or why
 * configs.json was rejected) is shown with the pack, with a button that copies it.
 *
 * <p>A pack is added by dropping its {@code .zip} on the screen, or by putting it in the folder.
 */
public final class ShaderPacksScreen extends PanelScreen {

    /** An Iris or OptiFine pack put in Radiante's folder: named as one on its card rather than marked as broken. */
    private static final String IRIS_PROBLEM = "screen.radiante.shader_packs.problem.iris";
    /** Icons by pack path and content, kept for the session as the addons' are. */
    private static final Map<String, Optional<Identifier>> ICONS = new HashMap<>();

    /** The screen to go back to, made when leaving: a settings screen has to read the new pack's settings. */
    private final Supplier<Screen> back;
    private List<Entry> packs = List.of();
    /** The packs the search lets through, in list order. */
    private List<Entry> shown = List.of();
    /** The picked pack, by path; kept while the screen is laid out again (a resize, a search). */
    private String selected;
    private boolean pickedFirst;
    private Component notice;
    private int noticeColor;
    private String typedSearch = "";

    public ShaderPacksScreen(Supplier<Screen> back) {
        super(Component.translatable("screen.radiante.shader_packs.title"));
        this.back = back;
    }

    /** This screen made again, to show what changed (the pack in use, a failure). */
    Screen reopened() {
        return new ShaderPacksScreen(this.back);
    }

    @Override
    protected void init() {
        this.packs = ShaderPackLibrary.scan();
        // Opens on the pack that just failed, whose report is what the player came back to, or else on the one in
        // use, so the list starts from where the player is.
        boolean first = !this.pickedFirst;
        if (first) {
            this.pickedFirst = true;
            ShaderPackTrial.Failure failure = ShaderPackTrial.lastFailure();
            this.selected = failure != null ? failure.packPath() : PipelineShaderPack.shaderPackPath();
        }
        filter();
        place();
        EditBox search = new EditBox(this.font, this.panelX, 11, this.panelW, 18,
            Component.translatable("options.radiante.search"));
        search.setHint(Component.translatable("options.radiante.search").withStyle(ChatFormatting.DARK_GRAY));
        search.setValue(this.typedSearch);
        search.setResponder(text -> {
            this.typedSearch = text;
            filter();
            fill();
        });
        addRenderableWidget(search);
        fill();
        if (first) {
            showPicked();
        }
    }

    private void filter() {
        String text = SettingsSearch.fold(this.typedSearch.trim());
        this.shown = this.packs.stream().filter(entry -> text.isEmpty()
            || SettingsSearch.matches(text, entry.displayName() + " " + entry.author())).toList();
    }

    private Entry pickedEntry() {
        int card = picked();
        return card < 0 ? null : this.shown.get(card);
    }

    private static boolean active(Entry entry) {
        return ShaderPackLibrary.samePack(entry.path(), PipelineShaderPack.shaderPackPath());
    }

    private static boolean failedLastTime(Entry entry) {
        ShaderPackTrial.Failure failure = ShaderPackTrial.lastFailure();
        return failure != null && ShaderPackLibrary.samePack(failure.packPath(), entry.path());
    }

    private static String fullReport(ShaderPackTrial.Failure failure) {
        return failure.packName() + " (" + failure.packPath() + ")\n" + String.join("\n", failure.lines());
    }

    // ---- the list ----

    @Override
    protected List<Card> cards() {
        List<Card> cards = new ArrayList<>();
        for (Entry entry : this.shown) {
            Component line = about(entry);
            int color = TEXT_DIM;
            if (IRIS_PROBLEM.equals(entry.problem())) {
                line = Component.literal("Iris / OptiFine");
            } else if (entry.problem() != null) {
                line = Component.translatable("screen.radiante.shader_packs.unusable");
                color = BAD;
            } else if (failedLastTime(entry)) {
                line = Component.translatable("screen.radiante.shader_packs.failed.short");
                color = BAD;
            }
            cards.add(new Card(Component.literal(entry.displayName()), line, color,
                active(entry) ? Component.translatable("screen.radiante.shader_packs.active") : null,
                entry.problem() != null));
        }
        return cards;
    }

    @Override
    protected int picked() {
        for (int i = 0; i < this.shown.size(); i++) {
            if (this.selected != null && ShaderPackLibrary.samePack(this.shown.get(i).path(), this.selected)) {
                return i;
            }
        }
        return -1;
    }

    @Override
    protected void pick(int card) {
        this.selected = this.shown.get(card).path();
        this.notice = null;
        fill();
        showPicked();
    }

    @Override
    protected Component listHint() {
        return Component.translatable("screen.radiante.shader_packs.hint", ShaderPackLibrary.FOLDER);
    }

    @Override
    protected Component emptyText() {
        return Component.translatable("options.radiante.search.none");
    }

    @Override
    protected void drawIcon(GuiGraphicsExtractor g, int card, int x, int y, int size) {
        Identifier icon = icon(this.shown.get(card));
        if (icon != null) {
            g.blit(icon, x, y, x + size, y + size, 0.0f, 1.0f, 0.0f, 1.0f);
        } else {
            // A pack without a picture: its first letter, on a colour that stays its own.
            String name = this.shown.get(card).displayName();
            g.fill(x, y, x + size, y + size, java.awt.Color.HSBtoRGB((name.hashCode() & 0xFFFF) / 65535.0f, 0.4f, 0.4f)
                | 0xFF000000);
            String letter = name.isEmpty() ? "?" : name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT);
            g.pose().pushMatrix();
            g.pose().translate(x + size / 2.0f, y + size / 2.0f);
            g.pose().scale(size / 16.0f, size / 16.0f);
            g.text(this.font, letter, -this.font.width(letter) / 2, -4, TEXT);
            g.pose().popMatrix();
        }
    }

    // ---- the picked pack ----

    @Override
    protected Component about(int card) {
        return about(this.shown.get(card));
    }

    /** Who made it and its version, or its file's name; or that it comes with Radiante. */
    private static Component about(Entry entry) {
        List<String> parts = new ArrayList<>();
        if (entry.builtIn()) {
            parts.add(Component.translatable("screen.radiante.shader_packs.built_in").getString());
        } else if (entry.author() != null) {
            parts.add(entry.author());
        }
        if (entry.version() != null) {
            parts.add(entry.version());
        }
        return Component.literal(parts.isEmpty() ? entry.fileName() : String.join("  ·  ", parts));
    }

    @Override
    protected void describe(int card) {
        if (this.notice != null) {
            say(this.notice, this.noticeColor);
        }
        if (card < 0) {
            say(Component.translatable("screen.radiante.shader_packs.hint.pick"), TEXT_DIM);
            return;
        }
        Entry entry = this.shown.get(card);
        if (entry.problem() != null) {
            say(Component.translatable(entry.problem(), entry.problemDetail()), BAD);
        } else if (ShaderPackTrial.trying(entry.path())) {
            say(Component.translatable("screen.radiante.shader_packs.trying"), ACCENT);
        }
        ShaderPackTrial.Failure failure = ShaderPackTrial.lastFailure();
        if (failure != null && failedLastTime(entry)) {
            say(Component.translatable("screen.radiante.shader_packs.failed", failure.packName()), BAD);
            say(failure.lines().isEmpty() ? Component.translatable("screen.radiante.shader_packs.failed.no_detail")
                : Component.literal(String.join("\n", failure.lines())), TEXT_DIM);
        }
        if (entry.problem() == null && Pipeline.fluxChosen() && Pipeline.fluxAvailable()
            && !Pipeline.fluxDraws(true, entry.path())) {
            say(Component.translatable("screen.radiante.shader_packs.drawn_by_pt"), ACCENT);
        }
        // Said before the pack is used and while it is: with Ray Reconstruction on, DLSS denoises in place of the
        // pack's own denoiser.
        if (entry.problem() == null && entry.ownDenoiser()
            && (Pipeline.usesRayReconstruction() || Pipeline.usesFlux())) {
            say(Component.translatable(Pipeline.usesFlux() ? "screen.radiante.shader_packs.own_denoiser.flux"
                : "screen.radiante.shader_packs.own_denoiser"), ACCENT);
        }
        ShaderPackInfo info = entry.info();
        List<Component> names = new ArrayList<>();
        for (ShaderPackInfo.Link link : info.links()) {
            names.add(link.known() ? Component.translatable("screen.radiante.shader_packs.link." + link.kind())
                : Component.literal(link.kind()));
        }
        body().links(names, info.links().stream().map(ShaderPackInfo.Link::address).toList());
        if (entry.description() != null && !entry.description().isBlank()) {
            say(Component.literal(entry.description()), TEXT);
        } else if (ShaderPackLibrary.samePack(entry.path(), PipelineShaderPack.builtInShaderPackPath())) {
            say(Component.translatable("screen.radiante.shader_packs.radiante_pt"), TEXT);
        }
        facts(entry);
        String about = ShaderPackLibrary.about(entry.path(), this.minecraft.options.languageCode);
        if (about != null && !about.isBlank()) {
            body().rule();
            body().page(PackMarkdown.parse(about), path -> picture(entry, path));
        }
    }

    /** The pack's card: who made it, what it is based on, its licence, what it is for and what it brings. */
    private void facts(Entry entry) {
        ShaderPackInfo info = entry.info();
        Map<String, Component> facts = new LinkedHashMap<>();
        // One author is under the name already.
        if (info.authors().size() > 1 || info.authors().stream().anyMatch(author -> author.role() != null)) {
            facts.put("authors", Component.literal(String.join("\n", info.authors().stream()
                .map(author -> author.role() == null ? author.name() : author.name() + " (" + author.role() + ")")
                .toList())));
        }
        if (info.credits() != null) {
            facts.put("credits", Component.literal(info.credits()));
        }
        if (entry.license() != null) {
            facts.put("licence", Component.literal(entry.license()));
        }
        if (info.madeFor() != null) {
            facts.put("made_for", Component.literal(info.madeFor()));
        }
        var settings = entry.problem() != null ? null : ShaderPackLibrary.settings(entry.path());
        if (settings != null && !settings.attributes().isEmpty()) {
            facts.put("settings", settings.presets().isEmpty()
                ? Component.literal(String.valueOf(settings.attributes().size()))
                : Component.translatable("screen.radiante.shader_packs.fact.settings.presets",
                    settings.attributes().size(), settings.presets().size()));
        }
        boolean works = entry.problem() == null && !entry.builtIn();
        if (facts.isEmpty() && !works) {
            return;
        }
        int column = 0;
        for (String fact : facts.keySet()) {
            column = Math.max(column, this.font.width(Component.translatable("screen.radiante.shader_packs.fact." + fact)));
        }
        if (works) {
            column = Math.max(column, this.font.width(Component.translatable("screen.radiante.shader_packs.fact.works")));
        }
        int width = column + 10;
        body().rule();
        body().gap(3);
        facts.forEach((fact, value) -> body().fact(
            Component.translatable("screen.radiante.shader_packs.fact." + fact), value, width, TEXT));
        if (works) {
            body().fact(Component.translatable("screen.radiante.shader_packs.fact.works"),
                Component.translatable("screen.radiante.shader_packs.fact.works.yes",
                    RadiantePlatform.INSTANCE.modVersion()), width, ACCENT);
        }
    }

    /** The largest side of a picture on a pack's page: a small file can unpack to gigabytes of pixels. */
    private static final int LARGEST_PICTURE = 2048;
    /** Pictures by pack and path, kept for the session; empty for one that cannot be shown. */
    private static final Map<String, Optional<PanelBody.Picture>> PICTURES = new HashMap<>();

    private static PanelBody.Picture picture(Entry entry, String path) {
        byte[] file = ShaderPackLibrary.picture(entry.path(), path);
        String key = entry.path() + "#" + path + "#" + Arrays.hashCode(file);
        return PICTURES.computeIfAbsent(key, ignored -> {
            int[] size = PackMarkdown.pngSize(file);
            if (size == null || size[0] > LARGEST_PICTURE || size[1] > LARGEST_PICTURE) {
                if (file != null) {
                    RadianteClient.LOGGER.warn("Shader pack {}: {} is not a PNG of at most {} pixels a side",
                        entry.path(), path, LARGEST_PICTURE);
                }
                return Optional.empty();
            }
            Identifier texture = texture("shader_pack_page/", key, file, false);
            return texture == null ? Optional.empty()
                : Optional.of(new PanelBody.Picture(texture, size[0], size[1]));
        }).orElse(null);
    }

    @Override
    protected List<Button> panelButtons() {
        List<Button> buttons = new ArrayList<>();
        Entry entry = pickedEntry();
        if (entry != null && active(entry)) {
            if (!ShaderPackLibrary.settings(entry.path()).attributes().isEmpty()) {
                buttons.add(new Button("screen.radiante.shader_packs.settings",
                    "screen.radiante.shader_packs.settings.tooltip", this::openSettings, true, true));
            }
        } else {
            buttons.add(new Button("screen.radiante.shader_packs.use", "screen.radiante.shader_packs.use.tooltip",
                this::use, entry != null && entry.problem() == null, true));
        }
        ShaderPackTrial.Failure failure = ShaderPackTrial.lastFailure();
        if (failure != null && entry != null && failedLastTime(entry)) {
            buttons.add(new Button("screen.radiante.shader_packs.copy_error", null,
                () -> this.minecraft.keyboardHandler.setClipboard(fullReport(failure)), true, false));
        }
        return buttons;
    }

    @Override
    protected List<Button> footButtons() {
        return List.of(
            new Button("screen.radiante.shader_packs.open_folder", "screen.radiante.shader_packs.open_folder.tooltip",
                () -> {
                    Path folder = ShaderPackLibrary.folder();
                    if (folder != null) {
                        VersionCompat.openFolder(folder);
                    }
                }, true, false),
            new Button("screen.radiante.shader_packs.refresh", null, this::rebuildWidgets, true, false));
    }

    // ---- what the clicks do ----

    private void note(Component text, int color) {
        this.notice = text;
        this.noticeColor = color;
        fill();
    }

    /** The pack's own page of the settings. */
    private void openSettings() {
        SettingsLayout.select(RadianteOptionsScreen.Category.PACK);
        onClose();
    }

    /** Switches to the picked pack, or says why it cannot be. */
    @Override
    protected void use() {
        Entry entry = pickedEntry();
        if (entry == null || entry.problem() != null || active(entry)) {
            return;
        }
        if (PipelineShaderPack.shaderPackUnavailable(entry.path())) {
            note(Component.translatable("screen.radiante.shader_packs.needs_emission"), BAD);
            return;
        }
        com.g2806.radiante.client.render.GpuCrashGuard.leaveSafeMode();
        if (!PipelineShaderPack.selectShaderPack(entry.path())) {
            return;
        }
        RadianteClient.LOGGER.info("Shader pack: {}", entry.path());
        ShaderPackTrial.begin(entry.path(), entry.displayName());
        BackgroundRebuild.open(this.minecraft, reopened(), true);
    }

    /** Packs dropped on the window go into the folder; one that is there already is left as it is. */
    @Override
    public void onFilesDrop(List<Path> files) {
        Path folder = ShaderPackLibrary.folder();
        if (folder == null) {
            return;
        }
        Component said = null;
        int color = ACCENT;
        for (Path file : files) {
            String name = file.getFileName().toString();
            if (!Files.isRegularFile(file) || !name.toLowerCase(Locale.ROOT).endsWith(".zip")) {
                said = Component.translatable("screen.radiante.shader_packs.drop.not_zip", name);
                color = BAD;
                continue;
            }
            Path target = folder.resolve(name);
            if (Files.exists(target)) {
                said = Component.translatable("screen.radiante.shader_packs.drop.exists", name);
                color = BAD;
                continue;
            }
            try {
                Files.createDirectories(folder);
                Files.copy(file, target);
                this.selected = ShaderPackLibrary.FOLDER + "/" + name;
                said = Component.translatable("screen.radiante.shader_packs.drop.added", name);
                color = ACCENT;
            } catch (IOException e) {
                RadianteClient.LOGGER.warn("Could not add the shader pack {}", file, e);
                said = Component.translatable("screen.radiante.shader_packs.drop.failed", name);
                color = BAD;
            }
        }
        if (said != null) {
            this.typedSearch = "";
            this.notice = said;
            this.noticeColor = color;
            this.rebuildWidgets();
            showPicked();
        }
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(this.back.get());
    }

    static Identifier icon(Entry entry) {
        if (entry.icon() == null) {
            return entry.builtIn() ? ICON : null;
        }
        String key = entry.path() + "#" + Arrays.hashCode(entry.icon());
        return ICONS.computeIfAbsent(key, ignored -> Optional.ofNullable(loadIcon(entry))).orElse(null);
    }

    private static Identifier loadIcon(Entry entry) {
        return texture("shader_pack_icon/", entry.path(), entry.icon(), true);
    }

    /** A texture made of a PNG of a pack's, or null when it cannot be read; an icon is made smaller first. */
    private static Identifier texture(String folder, String of, byte[] png, boolean icon) {
        NativeImage image = null;
        try {
            image = NativeImage.read(png);
            if (icon) {
                NativeImage shown = AddonIcons.shrink(image);
                if (shown != image) {
                    image.close();
                    image = shown;
                }
            }
            String name = of.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9/._-]", "_");
            Identifier id = Identifier.fromNamespaceAndPath("radiante",
                folder + name + "_" + Integer.toHexString(Arrays.hashCode(png)));
            // Where the texture owns the image from here on it closes it with itself; elsewhere the finally does.
            if (VersionCompat.registerImageTexture(id, () -> "Radiante shader pack picture " + of, image)) {
                image = null;
            }
            return id;
        } catch (IOException | RuntimeException e) {
            RadianteClient.LOGGER.warn("Shader pack picture {}: not a PNG that can be read", of, e);
            return null;
        } finally {
            if (image != null) {
                image.close();
            }
        }
    }
}
