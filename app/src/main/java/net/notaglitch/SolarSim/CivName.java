package net.notaglitch.SolarSim;

import java.text.Normalizer;
import java.util.Locale;

/** User-editable names for civilizations; never applied to NAG account identities. */
final class CivName {
    private CivName() {}

    static String safe(String raw) {
        if(raw==null)return "";
        String norm=Normalizer.normalize(raw,Normalizer.Form.NFKC);
        StringBuilder clean=new StringBuilder();
        boolean priorSpace=false;
        for(int i=0;i<norm.length();) {
            int ch=norm.codePointAt(i);
            i+=Character.charCount(ch);
            if(Character.isISOControl(ch) ||
                    Character.getType(ch)==Character.FORMAT ||
                    Character.getType(ch)==Character.SURROGATE ||
                    Character.getType(ch)==Character.PRIVATE_USE)continue;
            if(Character.isWhitespace(ch)) {
                if(clean.length()>0&&!priorSpace) {clean.append(' ');priorSpace=true;}
            } else if(Character.isLetterOrDigit(ch) || ch=='-' || ch=='\'') {
                clean.appendCodePoint(ch);priorSpace=false;
            }
            if(clean.codePointCount(0,clean.length())>32)return "";
        }
        return clean.toString().trim();
    }

    static boolean valid(String proposed) {
        if(proposed==null || !Normalizer.normalize(proposed,Normalizer.Form.NFKC).equals(safe(proposed)))
            return false;
        String name=safe(proposed);
        int length=name.codePointCount(0,name.length());
        if(length<3 || length>32 || !Character.isLetterOrDigit(name.codePointAt(0)))
            return false;
        return decent(name);
    }

    /** what a world, a station or a city may be called: "" for none, null for what can't be */
    static String place(String proposed) {
        if(proposed==null)return "";
        String name=safe(proposed);
        if(!Normalizer.normalize(proposed.trim(),Normalizer.Form.NFKC).equals(name))return null;
        if(name.isEmpty())return "";
        int length=name.codePointCount(0,name.length());
        return length>=2 && length<=Names.LONGEST && Character.isLetterOrDigit(name.codePointAt(0)) && decent(name) ? name : null;
    }

    private static boolean decent(String name) {
        String token=name.toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]","");
        // Basic abuse guard, not a substitute for provider-side moderation.
        for(String forbidden:new String[]{"fuck","shit","cunt","nigger","nigga",
                "faggot","retard","heilhitler","naziparty","whitepower",
                "rape","pedophile","porn","xxx"}) {
            if(token.contains(forbidden))return false;
        }
        String accountLike=name.toLowerCase(Locale.ROOT);
        return !accountLike.contains("notaglitch") && !accountLike.contains("not a glitch") &&
               !accountLike.contains("admin") && !accountLike.contains("moderator") &&
               !accountLike.contains("system message");
    }
}
