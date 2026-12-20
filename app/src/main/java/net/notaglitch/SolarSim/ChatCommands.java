package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Chat lines that start with "/" are commands, never chat. The host that receives one
 * (a dedicated server or a phone host) answers only the player who sent it, and the line
 * is never broadcast to other players.
 *
 * Player commands are open to everyone. Add new ones to {@link #PLAYER} and answer them in
 * {@link #player}. Operator commands exist only on dedicated servers (see DedicatedHost).
 */
final class ChatCommands {
    /** Commands every player may use: {name and arguments, what it does}. */
    static final String[][] PLAYER = {
            {"/help", "list the commands you can use"},
            {"/players", "who is in this galaxy"},
    };

    private ChatCommands() {}

    static boolean isCommand(String text) {
        return text != null && text.length() > 1 && text.charAt(0) == '/';
    }

    /** "/Cheats on" -> "cheats" */
    static String verb(String text) {
        if (!isCommand(text)) return "";
        String[] fields = text.trim().substring(1).split("\\s+", 2);
        return fields.length == 0 ? "" : fields[0].toLowerCase(Locale.ROOT);
    }

    static boolean isPlayerCommand(String verb) {
        for (String[] command : PLAYER) if (command[0].substring(1).split(" ")[0].equals(verb)) return true;
        return false;
    }

    /** The list /help prints: player commands, then the operator's own when there are any. */
    static String help(String[][] operator) {
        StringBuilder out = new StringBuilder("Commands:");
        for (String[] command : PLAYER) out.append("\n").append(command[0]).append(" - ").append(command[1]);
        if (operator != null && operator.length > 0) {
            out.append("\nOperator:");
            for (String[] command : operator) out.append("\n").append(command[0]).append(" - ").append(command[1]);
        }
        net.notaglitch.SolarSim.mods.ModManager mods = net.notaglitch.SolarSim.mods.ModManager.get();
        if (mods != null) {
            String[][] modCmds = mods.commandHelpLines();
            if (modCmds.length > 0) {
                out.append("\nMods:");
                for (String[] command : modCmds) out.append("\n").append(command[0]).append(" - ").append(command[1]);
            }
        }
        return out.toString();
    }

    /**
     * Answers a player command, or returns null when {@code verb} is not one.
     * {@code names} lists the players in the galaxy, as the host knows them.
     */
    static String player(String verb, List<String> names, String[][] operator) {
        switch (verb) {
            case "help":
                return help(operator);
            case "players":
                if (names == null || names.isEmpty()) return "No players are connected";
                return names.size() + (names.size() == 1 ? " player: " : " players: ") + String.join(", ", names);
            default: {
                net.notaglitch.SolarSim.mods.ModManager mods = net.notaglitch.SolarSim.mods.ModManager.get();
                if (mods != null) {
                    return mods.executeCommand(verb, "/" + verb, java.util.Optional.empty(), false);
                }
                return null;
            }
        }
    }

    static String unknown(String verb) {
        return "Unknown command /" + verb + ". Type /help for the list";
    }

    /** The players in the galaxy, from the host's roster ("id\tname" lines). */
    static List<String> names(Net net) {
        ArrayList<String> out = new ArrayList<>();
        if (net == null) return out;
        for (String line : net.roster()) {
            String name = line.substring(line.indexOf('\t') + 1).trim();
            if (!name.isEmpty()) out.add(name);
        }
        return out;
    }
}
