package dev.warband.data;

import com.google.gson.reflect.TypeToken;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

/** Name pool for bots, stored in config/warband/names.json. */
public class Names {
    private static final List<String> DEFAULTS = List.of(
            "AshenFox", "Bramble", "CinderKai", "DustWalker", "EchoRidge", "FernLoop", "Gravelbeard", "HollowPine",
            "IronMoth", "JasperVale", "Kestrel_9", "LumenRook", "MossyTom", "NightOtter", "OakenShield", "PebbleJay",
            "QuillRunner", "RustyNail", "SableWren", "ThornHollow", "UmberLynx", "VelvetCrow", "WillowByte", "XenoPike",
            "YarrowKid", "ZephyrMarsh", "Copperfin", "DriftLark", "Emberlyn", "FlintRowan", "GaleHopper", "HazelBadger",
            "InkSparrow", "Juniper_", "KnotWood", "LarkSpur", "MireHound", "Nettle", "OnyxHare", "Pinecone_Pete",
            "QuartzBee", "Ravenwick", "SlateHart", "TinderPaw", "Vantablue", "Wickerman_J", "BogWitch", "CragJumper",
            "DewDrop42", "Fennick", "Gorse", "Hawthorn_H", "Ivywind", "Marrow", "Sorrel", "Tallow",
            "Bracken", "Cobblepot_", "Merrow", "Skerry");

    private List<String> names = new ArrayList<>(DEFAULTS);

    private static Path file() {
        return Store.configDir().resolve("names.json");
    }

    public void load() {
        names = Store.read(file(), new TypeToken<ArrayList<String>>() {
        }.getType(), new ArrayList<>(DEFAULTS));
        if (!Files.exists(file())) save();
    }

    private void save() {
        Store.write(file(), names);
    }

    public List<String> all() {
        return names;
    }

    public boolean add(String name) {
        if (!name.matches("[A-Za-z0-9_]{1,16}") || names.stream().anyMatch(name::equalsIgnoreCase)) return false;
        names.add(name);
        save();
        return true;
    }

    public boolean remove(String name) {
        boolean removed = names.removeIf(name::equalsIgnoreCase);
        if (removed) save();
        return removed;
    }

    /** A random unused name; once the pool runs out, numbers are appended. Null if none can be found. */
    public String pick(Predicate<String> free) {
        List<String> pool = new ArrayList<>(names);
        if (pool.isEmpty()) pool.add("Bot");
        Collections.shuffle(pool);
        for (int suffix = 0; suffix < 100; suffix++) {
            for (String base : pool) {
                String name = base;
                if (suffix > 0) {
                    String tail = Integer.toString(suffix);
                    name = base.substring(0, Math.min(base.length(), 16 - tail.length())) + tail;
                }
                if (name.matches("[A-Za-z0-9_]{1,16}") && free.test(name)) return name;
            }
        }
        return null;
    }
}
