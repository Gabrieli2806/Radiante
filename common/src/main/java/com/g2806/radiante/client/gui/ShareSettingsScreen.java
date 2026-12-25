package com.g2806.radiante.client.gui;

import com.g2806.radiante.client.option.PresetLibrary;
import com.g2806.radiante.client.option.SettingsCode;
import com.g2806.radiante.client.pipeline.PipelineShaderPack;
import com.g2806.radiante.client.pipeline.ShaderPackLibrary;
import com.g2806.radiante.compat.VersionCompat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/**
 * Presets: the looks a player keeps, and sharing them. The list says which one is in use and how much each of the
 * others would change; the panel names what it would change, and has what is done with it. Saving one starts typing
 * its name, right where the name is shown.
 */
final class ShareSettingsScreen extends PanelScreen {

    private static final int NOTE = 0xFFE8C860;
    /** How many of the settings a preset would change are named. */
    private static final int NAMED = 8;

    private final Screen parent;
    /** A fresh settings screen, made after a preset is applied so it shows the new values. */
    private final Supplier<Screen> settings;
    private List<PresetLibrary.Preset> presets = List.of();
    /** Each preset read, and what it would change; read again whenever the list may have changed. */
    private List<SettingsCode.Parsed> parsed = List.of();
    private List<List<String>> changes = List.of();
    private int selected = -1;
    private boolean pickedCurrent;
    /** What a first click asked for and a second one does: neither can be undone. */
    private enum Confirm {
        NONE, OVERWRITE, DELETE
    }

    private Confirm confirm = Confirm.NONE;
    private boolean naming;
    private Component status;
    private int statusColor;
    private EditBox nameBox;

    ShareSettingsScreen(Screen parent, Supplier<Screen> settings) {
        super(Component.translatable("screen.radiante.share.title"));
        this.parent = parent;
        this.settings = settings;
    }

    @Override
    protected void init() {
        read();
        // Opens on the look in use, so the list starts from where the player is.
        boolean first = !this.pickedCurrent;
        if (first) {
            this.pickedCurrent = true;
            for (int i = 0; i < this.presets.size() && this.selected < 0; i++) {
                if (inUse(i)) {
                    this.selected = i;
                }
            }
            if (this.selected < 0 && !this.presets.isEmpty()) {
                this.selected = 0;
            }
        }
        if (this.selected >= this.presets.size()) {
            this.selected = -1;
        }
        this.naming &= this.selected >= 0;
        place();
        this.nameBox = null;
        if (this.naming) {
            int x = this.panelX + PAD + 40;
            this.nameBox = new EditBox(this.font, x, this.top + PAD + 7, this.panelX + this.panelW - PAD - x, 18,
                Component.translatable("screen.radiante.share.name"));
            this.nameBox.setMaxLength(40);
            this.nameBox.setValue(this.presets.get(this.selected).name());
            // Picked whole, so that typing replaces it.
            this.nameBox.moveCursorToEnd(false);
            this.nameBox.setHighlightPos(0);
            addRenderableWidget(this.nameBox);
            this.setFocused(this.nameBox);
        }
        fill();
        if (first) {
            showPicked();
        }
    }

    private void read() {
        this.presets = PresetLibrary.all();
        SettingsCode.Now now = new SettingsCode.Now();
        List<SettingsCode.Parsed> read = new ArrayList<>();
        List<List<String>> different = new ArrayList<>();
        for (PresetLibrary.Preset preset : this.presets) {
            SettingsCode.Parsed look = SettingsCode.parse(preset.code());
            read.add(look);
            different.add(look == null ? List.of() : SettingsCode.differences(look, now));
        }
        this.parsed = read;
        this.changes = different;
    }

    private boolean inUse(int preset) {
        return this.parsed.get(preset) != null && this.changes.get(preset).isEmpty();
    }

    /** The shader pack a preset was made with when it is not the one in use; null otherwise. */
    private String otherPack(int preset) {
        SettingsCode.Parsed look = this.parsed.get(preset);
        ShaderPackLibrary.Entry now = ShaderPackLibrary.entry(PipelineShaderPack.shaderPackPath());
        return look == null || look.pack() == null || now == null || look.pack().equals(now.displayName()) ? null
            : look.pack();
    }

    // ---- the list ----

    @Override
    protected List<Card> cards() {
        List<Card> cards = new ArrayList<>();
        for (int i = 0; i < this.presets.size(); i++) {
            cards.add(new Card(Component.literal(this.presets.get(i).name()), about(i), TEXT_DIM,
                inUse(i) ? Component.translatable("screen.radiante.share.in_use") : null, this.parsed.get(i) == null));
        }
        return cards;
    }

    @Override
    protected int picked() {
        return this.selected;
    }

    @Override
    protected void pick(int card) {
        finishNaming();
        this.selected = card;
        this.confirm = Confirm.NONE;
        this.status = null;
        this.rebuildWidgets();
        showPicked();
    }

    @Override
    protected Component listHint() {
        return Component.translatable("screen.radiante.share.message");
    }

    @Override
    protected Component emptyText() {
        return Component.translatable("screen.radiante.share.empty");
    }

    @Override
    protected void drawIcon(GuiGraphicsExtractor g, int card, int x, int y, int size) {
        // Two colours of its own, from its settings: enough to tell one from the next at a glance.
        int hash = this.presets.get(card).code().hashCode();
        float hue = (hash & 0xFFFF) / 65535.0f;
        int sky = java.awt.Color.HSBtoRGB(hue, 0.45f, 0.75f) | 0xFF000000;
        int land = java.awt.Color.HSBtoRGB(hue + 0.12f + ((hash >>> 16) & 0xFF) / 640.0f, 0.5f, 0.42f) | 0xFF000000;
        int unit = size / 8;
        g.fill(x, y, x + size, y + size, sky);
        g.fill(x + unit * 5, y + unit, x + unit * 7, y + unit * 3, 0xFFFFF3C4);
        g.fill(x, y + unit * 5, x + size, y + size, land);
        g.fill(x + unit, y + unit * 4, x + unit * 4, y + unit * 5, land);
    }

    // ---- the picked preset ----

    @Override
    protected Component about(int card) {
        SettingsCode.Parsed look = this.parsed.get(card);
        return look != null && look.pack() != null ? Component.literal(look.pack())
            : Component.translatable("screen.radiante.share.count", look == null ? 0 : look.count());
    }

    @Override
    protected void describe(int card) {
        if (this.status != null) {
            say(this.status, this.statusColor);
        }
        if (this.confirm != Confirm.NONE) {
            say(Component.translatable(this.confirm == Confirm.OVERWRITE ? "screen.radiante.share.update_warning"
                : "screen.radiante.share.delete_warning"), BAD);
        }
        if (this.naming) {
            say(Component.translatable("screen.radiante.share.naming"), TEXT_DIM);
            return;
        }
        if (card < 0) {
            say(Component.translatable("screen.radiante.share.hint.pick"), TEXT_DIM);
            return;
        }
        String pack = otherPack(card);
        if (pack != null) {
            say(Component.translatable("screen.radiante.share.other_pack", pack), NOTE);
        }
        List<String> different = this.changes.get(card);
        if (different.isEmpty()) {
            say(Component.translatable("screen.radiante.share.hint.in_use"), TEXT);
            return;
        }
        say(Component.translatable("screen.radiante.share.changes", different.size()), TEXT);
        // The settings with a name a player knows first: an attribute without one says little.
        List<String> names = new ArrayList<>();
        for (String name : different) {
            Component known = settingName(name);
            if (known != null && !names.contains(known.getString())) {
                names.add(known.getString());
            }
        }
        if (!names.isEmpty()) {
            boolean more = names.size() > NAMED || names.size() < different.size();
            say(Component.literal(String.join(", ", names.subList(0, Math.min(NAMED, names.size())))
                + (more ? "…" : "")), TEXT_DIM);
        }
    }

    /** What the settings call an option ("dayBrightness") or a module's attribute; null for one without a name. */
    private static Component settingName(String name) {
        if (name.contains(".attribute.")) {
            for (Tunable tunable : Tunable.ALL) {
                if (name.equals(tunable.attribute) || name.equals(tunable.twin)) {
                    return AdvancedOptions.known(tunable.key());
                }
            }
            return AdvancedOptions.known(name);
        }
        return AdvancedOptions.known("options.radiante."
            + name.replaceAll("([A-Z])", "_$1").toLowerCase(Locale.ROOT));
    }

    @Override
    protected EditBox nameField() {
        return this.nameBox;
    }

    @Override
    protected List<Button> panelButtons() {
        if (this.selected < 0) {
            return List.of();
        }
        if (this.naming) {
            return List.of(new Button("screen.radiante.share.name.done", null, () -> {
                finishNaming();
                this.rebuildWidgets();
            }, true, true));
        }
        boolean used = inUse(this.selected);
        List<Button> buttons = new ArrayList<>();
        buttons.add(new Button("screen.radiante.share.apply", "screen.radiante.share.apply.tooltip", this::use,
            !used && this.parsed.get(this.selected) != null, true));
        buttons.add(new Button("screen.radiante.share.copy", "screen.radiante.share.copy.tooltip", this::copySelected,
            true, false));
        buttons.add(confirmed(Confirm.OVERWRITE, "screen.radiante.share.update", this::updateSelected, !used));
        buttons.add(new Button("screen.radiante.share.rename", null, () -> {
            this.naming = true;
            this.confirm = Confirm.NONE;
            this.status = null;
            this.rebuildWidgets();
        }, true, false));
        buttons.add(confirmed(Confirm.DELETE, "screen.radiante.share.delete", this::deleteSelected, true));
        return buttons;
    }

    /** A button that asks for a second click, in red, before it does what it says. */
    private Button confirmed(Confirm what, String key, Runnable run, boolean enabled) {
        boolean asked = this.confirm == what;
        Component again = Component.translatable("screen.radiante.share.click_again");
        int room = Math.max(this.font.width(again), this.font.width(Component.translatable(key)));
        return new Button(asked ? again : Component.translatable(key),
            Component.translatable(key + ".tooltip"), () -> {
                if (asked) {
                    run.run();
                    return;
                }
                this.confirm = what;
                this.status = null;
                this.rebuildWidgets();
            }, enabled, false, asked ? BAD : TEXT, room);
    }

    @Override
    protected List<Button> footButtons() {
        return List.of(
            new Button("screen.radiante.share.save", "screen.radiante.share.save.tooltip",
                () -> keep(SettingsCode.export(), "screen.radiante.share.default_name"), true, this.presets.isEmpty()),
            new Button("screen.radiante.share.paste", "screen.radiante.share.paste.tooltip",
                this::importFromClipboard, true, false));
    }

    // ---- what the clicks do ----

    /** Puts a look in the library and starts typing its name; one that is there already is picked instead. */
    private void keep(String code, String defaultNameKey) {
        finishNaming();
        int before = PresetLibrary.all().size();
        int index = PresetLibrary.add(Component.translatable(defaultNameKey).getString(), code);
        if (index < 0) {
            tell(Component.translatable("screen.radiante.share.full"), BAD);
            return;
        }
        this.selected = index;
        this.confirm = Confirm.NONE;
        this.naming = PresetLibrary.all().size() > before;
        tell(this.naming ? null : Component.translatable("screen.radiante.share.already"), NOTE);
        showPicked();
    }

    private void importFromClipboard() {
        String code = this.minecraft.keyboardHandler.getClipboard();
        SettingsCode.Parsed look = SettingsCode.parse(code);
        if (look == null) {
            tell(Component.translatable("screen.radiante.share.invalid"), BAD);
            return;
        }
        keep(code, "screen.radiante.share.imported_name");
        if (look.skipped() > 0) {
            tell(Component.translatable("screen.radiante.share.skipped", look.skipped()), NOTE);
        }
    }

    private void finishNaming() {
        if (this.naming && this.nameBox != null) {
            PresetLibrary.rename(this.selected, this.nameBox.getValue());
        }
        this.naming = false;
    }

    @Override
    protected void use() {
        if (this.selected < 0 || this.parsed.get(this.selected) == null || inUse(this.selected)) {
            return;
        }
        boolean rebuild = SettingsCode.apply(this.parsed.get(this.selected));
        BackgroundRebuild.open(this.minecraft, this.settings.get(), rebuild);
    }

    private void copySelected() {
        this.minecraft.keyboardHandler.setClipboard(this.presets.get(this.selected).code());
        this.confirm = Confirm.NONE;
        tell(Component.translatable("screen.radiante.share.copied"), ACCENT);
    }

    private void updateSelected() {
        this.confirm = Confirm.NONE;
        PresetLibrary.replace(this.selected, SettingsCode.export());
        tell(Component.translatable("screen.radiante.share.updated"), ACCENT);
    }

    private void deleteSelected() {
        PresetLibrary.remove(this.selected);
        this.selected = Math.min(this.selected, PresetLibrary.all().size() - 1);
        this.confirm = Confirm.NONE;
        tell(Component.translatable("screen.radiante.share.deleted"), ACCENT);
    }

    private void tell(Component message, int color) {
        this.status = message;
        this.statusColor = color;
        this.rebuildWidgets();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.naming) {
            if (event.isEscape()) {
                // The name it had stays.
                this.naming = false;
                this.rebuildWidgets();
                return true;
            }
            if (event.isConfirmation()) {
                finishNaming();
                this.rebuildWidgets();
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        finishNaming();
        this.minecraft.gui.setScreen(this.parent);
    }
}
