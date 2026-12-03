package dev.warband.command;

import dev.warband.Warband;
import dev.warband.data.Config;
import dev.warband.data.Difficulty;
import dev.warband.data.Store;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/** Clickable chest screen for the settings. Works with vanilla clients. */
public final class SettingsMenu extends ChestMenu {
    private static final int PER_PAGE = 45;

    private final SimpleContainer view;
    private final List<Field> fields = new ArrayList<>();
    private int page;
    /** Null for the global settings, otherwise the difficulty being edited. */
    private final String difficulty;

    private SettingsMenu(int id, Inventory inventory, SimpleContainer view, String difficulty) {
        super(MenuType.GENERIC_9x6, id, inventory, view, 6);
        this.view = view;
        this.difficulty = difficulty;
        for (Field f : Config.fields(difficulty == null ? Config.class : Difficulty.class)) {
            // Text settings are edited with /wb config set.
            if (f.getType() != String.class || f.getName().startsWith("default") || f.getName().equals("formation")) fields.add(f);
        }
        draw();
    }

    public static void open(ServerPlayer player) {
        player.openMenu(new SimpleMenuProvider(
                (id, inventory, p) -> new SettingsMenu(id, inventory, new SimpleContainer(54), null),
                Component.literal("Warband settings")));
    }

    public static void openDifficulty(ServerPlayer player, String name) {
        player.openMenu(new SimpleMenuProvider(
                (id, inventory, p) -> new SettingsMenu(id, inventory, new SimpleContainer(54), name),
                Component.literal("Difficulty: " + name)));
    }

    private Object target() {
        return difficulty == null ? Warband.config() : Warband.config().difficulty(difficulty);
    }

    private static ItemStack icon(ItemStack stack, String title, String... lines) {
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(title).withStyle(ChatFormatting.YELLOW));
        List<Component> lore = new ArrayList<>();
        for (String l : lines) lore.add(Component.literal(l).withStyle(ChatFormatting.GRAY));
        stack.set(DataComponents.LORE, new ItemLore(lore));
        return stack;
    }

    private void draw() {
        view.clearContent();
        for (int i = 0; i < PER_PAGE && page * PER_PAGE + i < fields.size(); i++) {
            Field f = fields.get(page * PER_PAGE + i);
            Object value = Config.read(target(), f.getName());
            ItemStack stack;
            String hint;
            if (f.getType() == boolean.class) {
                stack = new ItemStack(Boolean.TRUE.equals(value) ? Items.LIME_DYE : Items.GRAY_DYE);
                hint = "Click to toggle";
            } else if (f.getType() == String.class) {
                stack = new ItemStack(Items.NAME_TAG);
                hint = "Click to cycle";
            } else {
                stack = new ItemStack(Items.COMPARATOR);
                hint = fraction(f.getName()) ? "Left +0.05, right -0.05, shift x5" : "Left +1, right -1, shift x10";
            }
            view.setItem(i, icon(stack, f.getName(), "Value: " + value, hint));
        }
        view.setItem(45, icon(new ItemStack(Items.ARROW), "Previous page"));
        view.setItem(53, icon(new ItemStack(Items.ARROW), "Next page"));
    }

    private static boolean fraction(String name) {
        return name.endsWith("Chance") || name.equals("attackCharge") || name.equals("reach");
    }

    private static String cycle(List<String> options, String current) {
        return options.get((options.indexOf(current) + 1) % options.size());
    }

    private void change(Field f, boolean decrease, boolean big) {
        Config c = Warband.config();
        String name = f.getName();
        Object target = target();
        Object value = Config.read(target, name);
        String next;
        if (value instanceof Boolean b) {
            next = Boolean.toString(!b);
        } else if (value instanceof Integer n) {
            next = Integer.toString(Math.max(0, n + (decrease ? -1 : 1) * (big ? 10 : 1)));
        } else if (value instanceof Double n) {
            double step = fraction(name) ? (big ? 0.25 : 0.05) : (big ? 10 : 1);
            next = Double.toString(Math.max(0, Math.round((n + (decrease ? -step : step)) * 100) / 100.0));
        } else {
            next = switch (name) {
                case "defaultDifficulty" -> cycle(new ArrayList<>(c.difficulties.keySet()), (String) value);
                case "defaultBehavior" -> cycle(List.of("passive", "defensive", "aggressive"), (String) value);
                case "defaultKit" -> {
                    List<String> kits = Warband.kits().names();
                    yield kits.isEmpty() ? (String) value : cycle(kits, (String) value);
                }
                case "formation" -> cycle(dev.warband.March.FORMATIONS, (String) value);
                default -> (String) value;
            };
        }
        Config.write(target, name, next);
        c.sanitize();
        Store.saveConfig(c);
        Warband.bots().all().forEach(b -> b.brain.refreshRules());
    }

    @Override
    public void clicked(int slot, int button, ClickType type, Player player) {
        // Never call super: nothing in this screen can be taken or moved.
        if (player instanceof ServerPlayer sp && WarbandCommand.isAdmin(sp)) {
            if (slot == 45 && page > 0) page--;
            else if (slot == 53 && (page + 1) * PER_PAGE < fields.size()) page++;
            else if (slot >= 0 && slot < PER_PAGE && page * PER_PAGE + slot < fields.size()
                    && (type == ClickType.PICKUP || type == ClickType.QUICK_MOVE)) {
                change(fields.get(page * PER_PAGE + slot), button == 1, type == ClickType.QUICK_MOVE);
            }
            draw();
        }
        sendAllDataToRemote();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slot) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }
}
