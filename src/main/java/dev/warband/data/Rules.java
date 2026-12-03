package dev.warband.data;

import dev.warband.Warband;

import java.util.List;
import java.util.Map;

/** Effective combat settings of one bot: its own override, else its team's, else the global setting. */
public final class Rules {
    public static final List<String> KEYS = List.of("useShield", "useBow", "useGapples", "usePotions", "useTotems",
            "usePearls", "useCobwebs", "targetPlayers", "targetBots", "targetMobs", "aggroRange");

    public boolean useShield, useBow, useGapples, usePotions, useTotems, usePearls, useCobwebs;
    public boolean targetPlayers, targetBots, targetMobs;
    public double aggroRange;

    public static Rules of(BotData data) {
        Config c = Warband.config();
        Rules r = new Rules();
        for (String key : KEYS) Config.write(r, key, String.valueOf(Config.read(c, key)));
        Team team = Warband.teams().get(data.team);
        if (team != null) r.apply(team.combat);
        r.apply(data.combat);
        r.aggroRange = Math.max(1, Math.min(128, r.aggroRange));
        return r;
    }

    private void apply(Map<String, String> overrides) {
        if (overrides == null) return;
        overrides.forEach((k, v) -> Config.write(this, k, v));
    }

    /** Stores or clears ("default") an override. Returns null on success, otherwise an error. */
    public static String override(Map<String, String> map, String key, String value) {
        if (!KEYS.contains(key)) return "Keys: " + KEYS;
        if (value.equals("default")) {
            map.remove(key);
            return null;
        }
        String problem = Config.write(new Rules(), key, value);
        if (problem == null) map.put(key, value);
        return problem;
    }
}
