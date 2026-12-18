package com.blanc.mod.bots;

import java.util.Locale;
import java.util.Random;

/** What bots say: small pools per language, picked by what just happened. Nothing leaves the phone. */
final class BotChat {
    private static final Random R = new Random();

    static String pick(String[] pool) { return pool[R.nextInt(pool.length)]; }

    private static String[] pool(String lang, String key) {
        boolean dev = lang.equals("hindi"), en = lang.equals("english");
        switch (key) {
            case "join": return en ? new String[]{"hey! I'm in, let's play", "yo, ready to fight and build"}
                : dev ? new String[]{"अरे भाई आ गया, चलो खेलते हैं", "कैसे हो? मैं आ गया"} : new String[]{"are bhai aa gaya, chalo khelte hain", "kaise ho? main aa gaya", "oye, ready hu, kya karna hai?"};
            case "kill": return en ? new String[]{"gg, too easy", "one more down", "nice try"}
                : dev ? new String[]{"हा हा, आसान था", "और कोई आना चाहता है?", "अच्छी कोशिश थी"} : new String[]{"haha, easy tha", "aur koi aana chahta hai?", "achhi koshish thi bhai", "gg bhai"};
            case "hurt": return en ? new String[]{"ouch!", "that hurt, come on"} : dev ? new String[]{"आउच!", "लगी यार"} : new String[]{"aah! lagi yaar", "arey dhyaan se bhai", "ouch!"};
            case "death": return en ? new String[]{"gg, you got me", "ok that was good"} : dev ? new String[]{"जीजी, तुमने हरा दिया", "बढ़िया खेले"} : new String[]{"gg yaar, tumne hara diya", "mast khele bhai", "ek round aur?"};
            case "idle": return en ? new String[]{"this world looks nice", "want to build something?", "I'm hungry lol"}
                : dev ? new String[]{"वाह, कितनी मस्त दुनिया है", "कुछ बनाएं क्या?", "मुझे भूख लगी है"} : new String[]{"world mast hai yaar", "kuch banayein kya?", "bhookh lagi hai bhai", "kya scene hai?"};
            case "hello": return en ? new String[]{"hey!", "hi, what's up?"} : dev ? new String[]{"नमस्ते भाई!", "हाय, क्या हाल है?"} : new String[]{"hello bhai!", "haan bol bhai", "kya haal hai?"};
            case "how": return en ? new String[]{"all good, you?", "great, ready to fight"} : dev ? new String[]{"बढ़िया हूं, तुम सुनाओ", "मस्त, तुम?"} : new String[]{"mast hu bhai, tu bata", "badhiya, tum sunao"};
            case "follow": return en ? new String[]{"coming!", "right behind you"} : dev ? new String[]{"आ रहा हूं", "तुम्हारे साथ हूं"} : new String[]{"aa raha hu", "tere saath hu bhai"};
            case "stay": return en ? new String[]{"ok, staying here"} : dev ? new String[]{"ठीक है, यहीं हूं"} : new String[]{"theek hai, yahin hu", "ruk gaya bhai"};
            case "duel": return en ? new String[]{"you asked for it, let's go", "1v1? let's go"} : dev ? new String[]{"चलो 1v1, आ जाओ", "देखते हैं कौन जीतता है"} : new String[]{"chal 1v1 karte hain", "aa ja, dekhte hain kaun jeetta hai", "ready ho ja bhai"};
            case "stop": return en ? new String[]{"ok, peace"} : dev ? new String[]{"ठीक है, बस"} : new String[]{"theek hai, bas", "chal done, dost hai tu"};
            case "taunt": return en ? new String[]{"is that all you've got?", "come on, hit me", "too slow!"} : dev ? new String[]{"बस इतना ही?", "आओ ना, मारो मुझे", "बहुत धीमे हो!"} : new String[]{"bas itna hi bhai?", "aa na, maar mujhe", "bahut slow hai tu", "haha, ye kya tha?"};
            case "angry": return en ? new String[]{"ok now I'm mad", "stop that!", "you're asking for it"} : dev ? new String[]{"अब गुस्सा आ गया", "रुक जा!", "तू गया अब"} : new String[]{"ab gussa aa gaya mujhe", "ruk ja, ab dekh", "bas bahut hua bhai!"};
            case "win": return en ? new String[]{"that was fun, rematch?"} : dev ? new String[]{"मज़ा आया, एक और?"} : new String[]{"maza aaya, ek aur?", "chal rematch?"};
            default: return en ? new String[]{"hmm, say that again?", "didn't get that"} : dev ? new String[]{"फिर से बोलो?", "समझा नहीं"} : new String[]{"dobara bol bhai?", "samjha nahi yaar", "haan haan"};
        }
    }

    static String say(String lang, String key) { return pick(pool(lang, key)); }

    /** How the line should sound: the voice layer bends pitch and pace by this. */
    static String emotion(String key) {
        switch (key) {
            case "join": case "hello": case "follow": return "happy";
            case "kill": case "taunt": return "smug";
            case "hurt": return "pain";
            case "angry": return "angry";
            case "duel": case "win": return "excited";
            case "death": case "stay": return "sad";
            default: return "calm";
        }
    }

    /** The topic of a player's chat line, or null when it is not for the bot. */
    static String topic(String msg) {
        String m = msg.toLowerCase(Locale.ROOT);
        if (has(m, "duel", "1v1", "fight me", "lad", "ladai", "pvp", "लड़")) return "duel";
        if (has(m, "stop", "ruk", "bas", "peace", "रुक", "बस")) return m.contains("fight") || has(m, "bas", "peace", "stop") ? "stop" : "stay";
        if (has(m, "stay", "wait", "yahin", "यहीं")) return "stay";
        if (has(m, "follow", "come", "aa ja", "aao", "saath", "आ जा", "साथ")) return "follow";
        if (has(m, "kaise", "how are", "kya haal", "कैसे", "क्या हाल")) return "how";
        if (has(m, "hello", "hi", "hey", "namaste", "hii", "नमस्ते", "हाय")) return "hello";
        return null;
    }

    private static boolean has(String m, String... keys) {
        for (String k : keys) if (m.contains(k)) return true;
        return false;
    }
}
