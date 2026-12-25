package net.trycore;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Messages {
    public static final Map<String, List<String>> CHATS = new LinkedHashMap<>();
    public static int version = 0;

    static void handle(String line) {
        if (!match(TryCore.config.incoming, line, false)) {
            match(TryCore.config.outgoing, line, true);
        }
    }

    static void add(String name, String text, boolean own) {
        List<String> chat = CHATS.computeIfAbsent(name, k -> new ArrayList<>());
        chat.add((own ? TryCore.t("Du: ", "You: ") : name + ": ") + text);
        if (chat.size() > 100) chat.removeFirst();
        version++;
    }

    private static boolean match(List<String> patterns, String line, boolean own) {
        for (String p : patterns) {
            Matcher m = Pattern.compile(p).matcher(line);
            if (!m.matches()) continue;
            String name = m.group("name");
            List<String> chat = CHATS.computeIfAbsent(name, k -> new ArrayList<>());
            chat.add((own ? TryCore.t("Du: ", "You: ") : name + ": ") + m.group("text"));
            if (chat.size() > 100) chat.removeFirst();
            version++;
            return true;
        }
        return false;
    }
}
