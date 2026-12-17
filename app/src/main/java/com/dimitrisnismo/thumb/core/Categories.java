package com.dimitrisnismo.thumb.core;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Sorts apps into a handful of tabs without asking the user anything. It goes by what the app
 * says about itself, then by its package name and its label. A wrong guess is one tap to fix
 * ("Move to tab"), so the rules here are deliberately simple. Pure logic, no Android.
 */
public final class Categories {
    public static final String ALL = "all";
    public static final String SOCIAL = "social";
    public static final String MEDIA = "media";
    public static final String GAMES = "games";
    public static final String WORK = "work";
    public static final String MONEY = "money";
    public static final String TOOLS = "tools";
    public static final String MORE = "more";

    /** The order the tabs appear in, after "all". */
    public static final List<String> ORDER =
            Collections.unmodifiableList(Arrays.asList(SOCIAL, MEDIA, GAMES, WORK, MONEY, TOOLS, MORE));

    // What Android calls them (ApplicationInfo.CATEGORY_*).
    public static final int A_UNDEFINED = -1;
    public static final int A_GAME = 0;
    public static final int A_AUDIO = 1;
    public static final int A_VIDEO = 2;
    public static final int A_IMAGE = 3;
    public static final int A_SOCIAL = 4;
    public static final int A_NEWS = 5;
    public static final int A_MAPS = 6;
    public static final int A_PRODUCTIVITY = 7;
    public static final int A_ACCESSIBILITY = 8;

    /** Well-known apps by the start of their package name. Checked first; the longest match wins. */
    private static final String[][] KNOWN = {
        {SOCIAL, "com.whatsapp", "com.viber", "org.telegram", "org.thoughtcrime.securesms", "com.facebook",
            "com.instagram", "com.twitter", "com.zhiliaoapp", "com.ss.android.ugc", "com.snapchat", "com.discord",
            "com.linkedin", "com.reddit", "com.pinterest", "com.skype", "com.tencent.mm", "jp.naver.line",
            "com.google.android.gm", "com.google.android.apps.messaging", "com.google.android.dialer",
            "com.google.android.contacts", "com.google.android.apps.tachyon", "com.microsoft.office.outlook",
            "com.samsung.android.messaging", "com.samsung.android.dialer", "com.samsung.android.app.contacts",
            "com.android.dialer", "com.android.contacts", "com.android.mms", "com.android.messaging",
            "com.android.email", "com.tinder", "com.bumble", "org.joinmastodon", "xyz.blueskyweb"},
        {MEDIA, "com.google.android.youtube", "com.google.android.apps.youtube", "com.spotify", "com.netflix",
            "com.google.android.apps.photos", "com.google.android.GoogleCamera", "com.android.camera",
            "com.sec.android.app.camera", "com.sec.android.gallery3d", "com.android.gallery3d", "com.amazon.avod",
            "com.disney", "com.hbo", "tv.twitch", "com.soundcloud", "deezer.android", "com.shazam", "com.audible",
            "com.amazon.kindle", "com.google.android.apps.books", "com.google.android.apps.podcasts",
            "com.google.android.apps.magazines", "com.google.android.videos", "org.videolan", "com.apple.android.music",
            "com.google.android.apps.recorder", "com.sec.android.app.music", "com.google.android.apps.tv"},
        {GAMES, "com.google.android.play.games", "com.supercell", "com.king.", "com.rovio", "com.roblox",
            "com.mojang", "com.valvesoftware", "com.epicgames", "com.nintendo", "com.tencent.ig", "com.activision",
            "com.ea.", "com.gameloft", "com.miniclip", "com.playrix", "com.outfit7", "com.chess"},
        {WORK, "com.google.android.apps.docs", "com.google.android.calendar", "com.google.android.keep",
            "com.google.android.apps.tasks", "com.google.android.apps.meetings", "com.google.android.apps.dynamite",
            "com.microsoft.office", "com.microsoft.teams", "com.microsoft.skydrive", "com.microsoft.todos",
            "com.Slack", "com.slack", "us.zoom", "com.atlassian", "com.trello", "com.asana", "notion.id",
            "com.dropbox", "com.adobe.reader", "com.github", "com.hubspot", "com.salesforce", "com.figma",
            "com.samsung.android.calendar", "com.samsung.android.app.notes", "com.android.calendar",
            "com.anthropic", "com.openai", "com.evernote", "com.todoist", "com.ticktick", "com.clickup",
            "com.monday", "com.datadog", "com.microsoft.powerbi", "com.realvnc", "com.teamviewer"},
        {MONEY, "com.revolut", "com.paypal", "com.google.android.apps.walletnfcrel", "com.google.android.apps.nbu.paisa",
            "com.transferwise", "de.number26", "com.vivawallet", "com.binance", "com.coinbase", "com.etoro",
            "com.samsung.android.spay", "com.samsung.android.samsungpay", "gr.winbank", "com.EurobankEFG",
            "com.nbg", "gr.alpha", "com.klarna", "com.stripe", "com.wise"},
        {TOOLS, "com.android.settings", "com.android.vending", "com.android.chrome", "org.mozilla",
            "com.microsoft.emmx", "com.opera", "com.brave", "com.duckduckgo", "com.sec.android.app.sbrowser",
            "com.google.android.apps.maps", "com.waze", "com.google.android.calculator", "com.android.calculator",
            "com.sec.android.app.popupcalculator", "com.google.android.deskclock", "com.android.deskclock",
            "com.sec.android.app.clockpackage", "com.google.android.apps.nbu.files", "com.android.documentsui",
            "com.sec.android.app.myfiles", "com.google.android.apps.translate", "com.google.android.googlequicksearchbox",
            "com.google.ar.lens", "com.google.android.apps.authenticator", "com.azure.authenticator",
            "com.google.android.apps.wellbeing", "com.google.android.apps.safetyhub", "com.google.android.apps.adm",
            "com.google.android.apps.chromecast", "com.google.android.apps.weather", "com.samsung.android.lool",
            "com.google.android.apps.tips", "com.android.stk", "com.google.android.apps.pixel",
            "com.google.android.apps.accessibility", "com.google.android.apps.restore"}
    };

    /** Words to look for in a package name, in this order. */
    private static final String[][] PACKAGE_WORDS = {
        {GAMES, "game", ".games", "puzzle", "casino", "poker", "sudoku", "solitaire"},
        {SOCIAL, "messag", "messenger", "dialer", "contacts", ".mms", ".sms", "mail", "chat", "social", "dating"},
        {MEDIA, "music", "video", "player", "camera", "gallery", "photo", "podcast", "radio", "stream", ".tv",
            "news", "books", "reader", "audio", "movie"},
        {WORK, "office", "calendar", "notes", "docs", "sheets", "slides", "tasks", "todo", "pdf", "scanner",
            "meeting", "workspace"},
        {MONEY, "bank", "wallet", "payment", "paypal", "finance", "invest", "trading", "crypto", "broker"},
        {TOOLS, "settings", "calculator", "clock", "files", "filemanager", "browser", "maps", "navigation", "weather",
            "translate", "flashlight", "compass", "recorder", "authenticator", "vpn", "security", "cleaner",
            "launcher", "keyboard", "update", "backup", "store", "market"}
    };

    /** Words to look for in the app's name (lower case, no accents), English and Greek. */
    private static final String[][] LABEL_WORDS = {
        {GAMES, "game", "\u03c0\u03b1\u03b9\u03c7\u03bd\u03b9\u03b4"},
        {SOCIAL, "phone", "messages", "contacts", "mail", "chat", "\u03c4\u03b7\u03bb\u03b5\u03c6\u03c9\u03bd\u03bf", "\u03bc\u03b7\u03bd\u03c5\u03bc\u03b1\u03c4\u03b1", "\u03b5\u03c0\u03b1\u03c6\u03b5\u03c2"},
        {MEDIA, "music", "video", "camera", "gallery", "photos", "radio", "podcast", "tv", "\u03bc\u03bf\u03c5\u03c3\u03b9\u03ba\u03b7", "\u03ba\u03b1\u03bc\u03b5\u03c1\u03b1",
            "\u03c6\u03c9\u03c4\u03bf\u03b3\u03c1\u03b1\u03c6\u03b9\u03b5\u03c2", "\u03c3\u03c5\u03bb\u03bb\u03bf\u03b3\u03b7", "\u03b2\u03b9\u03bd\u03c4\u03b5\u03bf"},
        {WORK, "calendar", "notes", "docs", "sheets", "tasks", "office", "\u03b7\u03bc\u03b5\u03c1\u03bf\u03bb\u03bf\u03b3\u03b9\u03bf", "\u03c3\u03b7\u03bc\u03b5\u03b9\u03c9\u03c3\u03b5\u03b9\u03c2", "\u03b5\u03c1\u03b3\u03b1\u03c3\u03b9\u03b5\u03c2"},
        {MONEY, "bank", "banking", "wallet", "pay", "\u03c4\u03c1\u03b1\u03c0\u03b5\u03b6\u03b1", "\u03c0\u03bb\u03b7\u03c1\u03c9\u03bc", "\u03c0\u03bf\u03c1\u03c4\u03bf\u03c6\u03bf\u03bb\u03b9"},
        {TOOLS, "settings", "calculator", "clock", "files", "maps", "weather", "translate", "browser", "\u03c1\u03c5\u03b8\u03bc\u03b9\u03c3\u03b5\u03b9\u03c2",
            "\u03b1\u03c1\u03b9\u03b8\u03bc\u03bf\u03bc\u03b7\u03c7\u03b1\u03bd\u03b7", "\u03c1\u03bf\u03bb\u03bf\u03b9", "\u03b1\u03c1\u03c7\u03b5\u03b9\u03b1", "\u03c7\u03b1\u03c1\u03c4\u03b5\u03c2", "\u03ba\u03b1\u03b9\u03c1\u03bf\u03c2", "\u03bc\u03b5\u03c4\u03b1\u03c6\u03c1\u03b1\u03c3\u03b7"}
    };

    static {
        // Labels are compared folded (lower case, no accents, one kind of sigma); fold the words the same way.
        for (String[] row : LABEL_WORDS) {
            for (int i = 1; i < row.length; i++) row[i] = Initials.fold(row[i]);
        }
    }

    private Categories() {}

    public static boolean isKnown(String id) {
        return ALL.equals(id) || ORDER.contains(id);
    }

    /**
     * @param androidCategory what the app declares (ApplicationInfo.category), or {@link #A_UNDEFINED}
     * @param isGame whether the app flags itself as a game
     * @param pkg package name
     * @param foldedLabel the app's name in lower case without accents
     */
    public static String of(int androidCategory, boolean isGame, String pkg, String foldedLabel) {
        String p = pkg == null ? "" : pkg;
        String best = null;
        int bestLen = 0;
        for (String[] row : KNOWN) {
            for (int i = 1; i < row.length; i++) {
                String prefix = row[i];
                if (prefix.length() > bestLen && matchesPrefix(p, prefix)) {
                    best = row[0];
                    bestLen = prefix.length();
                }
            }
        }
        if (best != null) return best;

        if (isGame || androidCategory == A_GAME) return GAMES;
        switch (androidCategory) {
            case A_AUDIO:
            case A_VIDEO:
            case A_IMAGE:
            case A_NEWS:
                return MEDIA;
            case A_SOCIAL:
                return SOCIAL;
            case A_PRODUCTIVITY:
                return WORK;
            case A_MAPS:
            case A_ACCESSIBILITY:
                return TOOLS;
            default:
                break;
        }

        String lower = p.toLowerCase(java.util.Locale.ROOT);
        String byPackage = firstMatch(PACKAGE_WORDS, lower);
        if (byPackage != null) return byPackage;
        String byLabel = firstWord(LABEL_WORDS, foldedLabel == null ? "" : foldedLabel);
        return byLabel != null ? byLabel : MORE;
    }

    /** "com.king." matches by plain prefix; "com.viber" matches itself and "com.viber.voip", not "com.viberx". */
    private static boolean matchesPrefix(String pkg, String prefix) {
        if (!pkg.startsWith(prefix)) return false;
        return prefix.endsWith(".") || pkg.length() == prefix.length() || pkg.charAt(prefix.length()) == '.';
    }

    /** Like {@link #firstMatch}, but the word has to begin a word of the text: "phone" is not in "Headphones". */
    private static String firstWord(String[][] table, String text) {
        if (text.isEmpty()) return null;
        for (String[] row : table) {
            for (int i = 1; i < row.length; i++) {
                int at = text.indexOf(row[i]);
                while (at >= 0) {
                    if (at == 0 || !Character.isLetterOrDigit(text.charAt(at - 1))) return row[0];
                    at = text.indexOf(row[i], at + 1);
                }
            }
        }
        return null;
    }

    private static String firstMatch(String[][] table, String text) {
        if (text.isEmpty()) return null;
        for (String[] row : table) {
            for (int i = 1; i < row.length; i++) {
                if (text.contains(row[i])) return row[0];
            }
        }
        return null;
    }
}
