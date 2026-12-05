// Java port of OfflineIntent.kt, ONLY to check the parsing rules on a computer (Kotlin cannot be compiled without the
// Android SDK). It mirrors the Kotlin line by line; if you change one, change the other. Run: java OfflineCheck.java
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

public class OfflineCheck {
    static final String DEV = "०१२३४५६७८९";
    static final String UNITS = "सेकंड|सेकण्ड|सैकंड|second|sec|मिनट|मिनिट|minute|min|घंटे|घंटा|घण्टे|घण्टा|hour|hr";
    static String nf(String s) { return Normalizer.normalize(s, Normalizer.Form.NFC); }
    static Pattern rx(String p) { return Pattern.compile(nf(p)); }
    static String w(String x) { return "(?<![\\p{L}\\p{M}\\p{N}])(?:" + x + ")(?![\\p{L}\\p{M}\\p{N}])"; }
    static boolean has(Pattern p, String s) { return p.matcher(s).find(); }

    static String norm(String s) {
        StringBuilder sb = new StringBuilder();
        String n = Normalizer.normalize(s, Normalizer.Form.NFC).toLowerCase().trim();
        for (char ch : n.toCharArray()) { int i = DEV.indexOf(ch); sb.append(i >= 0 ? (char) ('0' + i) : ch); }
        return sb.toString().replaceAll("\\s+", " ").replaceAll("[\\s।.!,;:]+$", "").trim();
    }

    static final Pattern TIMER_WORD = rx("टाइमर|टाईमर|timer");
    static final Pattern ALARM_WORD = rx("अलार्म|alarm|जगा दो|जगा देना|जगा दीजिए|जगाओ|उठा दो|उठा देना|उठा दीजिए|उठाओ|wake me");
    static final Pattern LATER = rx("बाद|में|later|after|" + w("in"));
    static final Pattern DURATION = rx("(\\d+)\\s*(" + UNITS + ")");
    static final Pattern HALF_HOUR = rx("आधा घंटा|आधे घंटे|आधा घण्टा|आधे घण्टे|half an hour|half hour");
    static final Pattern CLOCK = rx("(?<!\\d)(\\d{1,2})(?:[:.](\\d{2}))?(?!\\d)\\s*(a\\.m\\.?(?![a-z])|p\\.m\\.?(?![a-z])|am(?![a-z])|pm(?![a-z])|बजे|baje|बजकर)?");
    static final Pattern TORCH_WORD = rx("टॉर्च|टार्च|टोर्च|torch|flashlight|फ्लैशलाइट|फ़्लैशलाइट");
    static final Pattern DND_WORD = rx("डू नॉट डिस्टर्ब|do not disturb|dnd|डीएनडी");
    static final Pattern ON = rx("जला|चालू|ऑन|खोल|" + w("on|open|start"));
    static final Pattern OFF = rx("बंद|ऑफ|बुझा|" + w("off|stop"));
    static final Pattern NEG = rx("नहीं|" + w("मत|not|don'?t|never|no"));
    static final Pattern QUESTION = rx("\\?|कैसे|कैसा|कैसी|क्यों|क्या|कौन|कब |कहाँ|कहां|" + w("how|why|what|when|which"));
    static final Pattern OPEN_POST = rx("^(.{2,30}?)\\s*(?:ऐप\\s*|app\\s*)?(?:को\\s*)?(?:खोलो|खोल दो|खोलिए|खोलिये|खोलें|खोल दीजिए|चलाओ|open|launch)$");
    static final Pattern OPEN_PRE = rx("^(?:open|launch|start)\\s+(.{2,30})$");
    static final Set<String> FILLER = new HashSet<>(Arrays.asList("app", "the", "ऐप", "मेरा", "मेरी", "मेरे", "का", "की", "के", "को", "please", "plz", "जरा", "अभी"));
    static final Set<String> NOT_AN_APP = new HashSet<>(Arrays.asList("इसे", "उसे", "यह", "वह", "वो", "ये", "कुछ", "सब", "यहाँ", "वहाँ", "it", "this", "that", "something", "everything"));

    static final Map<String, Integer> NUMWORDS = new LinkedHashMap<>();
    static final String[] EN_ONES = {"one","two","three","four","five","six","seven","eight","nine"};
    static final String[] EN_TEENS = {"ten","eleven","twelve","thirteen","fourteen","fifteen","sixteen","seventeen","eighteen","nineteen"};
    static final String[] EN_TENS = {"twenty","thirty","forty","fifty","sixty","seventy","eighty","ninety"};
    static {
        Object[] kv = { "एक",1,"दो",2,"तीन",3,"चार",4,"पाँच",5,"पांच",5,"छह",6,"छः",6,"छे",6,"छ",6,"सात",7,"आठ",8,"नौ",9,"दस",10,"ग्यारह",11,"बारह",12,"तेरह",13,"चौदह",14,"पंद्रह",15,"पन्द्रह",15,"सोलह",16,"सत्रह",17,"अठारह",18,"उन्नीस",19,"उनीस",19,"बीस",20,"इक्कीस",21,"बाईस",22,"तेईस",23,"चौबीस",24,"पच्चीस",25,"छब्बीस",26,"सत्ताईस",27,"अट्ठाईस",28,"अठाईस",28,"उनतीस",29,"तीस",30,"इकतीस",31,"इकत्तीस",31,"बत्तीस",32,"तैंतीस",33,"चौंतीस",34,"पैंतीस",35,"छत्तीस",36,"सैंतीस",37,"अड़तीस",38,"उनतालीस",39,"चालीस",40,"इकतालीस",41,"बयालीस",42,"तैंतालीस",43,"चवालीस",44,"चौवालीस",44,"पैंतालीस",45,"छियालीस",46,"सैंतालीस",47,"अड़तालीस",48,"उनचास",49,"पचास",50,"इक्यावन",51,"बावन",52,"तिरपन",53,"तिरेपन",53,"चौवन",54,"पचपन",55,"छप्पन",56,"सत्तावन",57,"अट्ठावन",58,"अठावन",58,"उनसठ",59,"साठ",60,"इकसठ",61,"बासठ",62,"तिरसठ",63,"चौंसठ",64,"पैंसठ",65,"छियासठ",66,"सड़सठ",67,"अड़सठ",68,"उनहत्तर",69,"सत्तर",70,"इकहत्तर",71,"बहत्तर",72,"तिहत्तर",73,"चौहत्तर",74,"पचहत्तर",75,"छिहत्तर",76,"सतहत्तर",77,"अठहत्तर",78,"उन्यासी",79,"अस्सी",80,"इक्यासी",81,"बयासी",82,"तिरासी",83,"चौरासी",84,"पचासी",85,"छियासी",86,"सत्तासी",87,"अट्ठासी",88,"नवासी",89,"नब्बे",90,"इक्यानवे",91,"बानवे",92,"तिरानवे",93,"चौरानवे",94,"पंचानवे",95,"छियानवे",96,"सत्तानवे",97,"अट्ठानवे",98,"निन्यानवे",99 };
        for (int x = 0; x < kv.length; x += 2) NUMWORDS.put(nf((String) kv[x]), Integer.valueOf((String) kv[x + 1].toString()));
        NUMWORDS.put("a", 1); NUMWORDS.put("an", 1);
        for (int i = 0; i < EN_ONES.length; i++) NUMWORDS.put(EN_ONES[i], i + 1);
        for (int i = 0; i < EN_TEENS.length; i++) NUMWORDS.put(EN_TEENS[i], 10 + i);
        for (int t = 0; t < EN_TENS.length; t++) {
            NUMWORDS.put(EN_TENS[t], 20 + t * 10);
            for (int i = 0; i < EN_ONES.length; i++) NUMWORDS.put(EN_TENS[t] + " " + EN_ONES[i], 20 + t * 10 + i + 1);
        }
    }
    static String alt(Collection<String> keys) {
        List<String> l = new ArrayList<>(keys); l.sort((a, b) -> b.length() - a.length());
        StringBuilder sb = new StringBuilder();
        for (String k : l) { if (sb.length() > 0) sb.append("|"); sb.append(k.replace(" ", "[ -]")); }
        return sb.toString();
    }
    static final String NOT_WORD_BEFORE = "(?<![\\p{L}\\p{M}\\p{N}])", NOT_WORD_AFTER = "(?![\\p{L}\\p{M}\\p{N}])";
    static final Pattern NUM_RX = rx(NOT_WORD_BEFORE + "(" + alt(NUMWORDS.keySet()) + ")(?=\\s*(?:" + UNITS + "|बजे|baje|बजकर|बजने|o'?clock|a\\.m|p\\.m|am(?![a-z])|pm(?![a-z])))");
    static final Pattern NUM_AFTER_BAJKAR = rx("(?<=बजकर )(" + alt(NUMWORDS.keySet()) + ")" + NOT_WORD_AFTER);
    static String numWords(String s) {
        String a = replaceAll(NUM_RX, s, m -> { Integer v = NUMWORDS.get(m.group().replace('-', ' ')); return v == null ? m.group() : String.valueOf(v); });
        return replaceAll(NUM_AFTER_BAJKAR, a, m -> { Integer v = NUMWORDS.get(m.group().replace('-', ' ')); return v == null ? m.group() : String.valueOf(v); });
    }

    static final Pattern FRAC = rx("(डेढ़|ढाई|आधा|आधे|पौन|सवा|साढ़े|पौने)\\s*(\\d+)?\\s*(" + UNITS + ")");
    static final String W_SADHE = nf("साढ़े"), W_SAVA = nf("सवा"), W_PAUNE = nf("पौने");
    static final Map<String, Double> WHOLE_FRACS = new HashMap<>();
    static { WHOLE_FRACS.put(nf("डेढ़"), 1.5); WHOLE_FRACS.put(nf("ढाई"), 2.5); WHOLE_FRACS.put(nf("आधा"), 0.5); WHOLE_FRACS.put(nf("आधे"), 0.5); WHOLE_FRACS.put(nf("पौन"), 0.75); }
    static final Pattern SADHE_CLOCK = rx("साढ़े\\s*(\\d{1,2})\\s*(?=बजे|baje)");
    static final Pattern SAVA_CLOCK = rx("सवा\\s*(\\d{1,2})\\s*(?=बजे|baje)");
    static final Pattern PAUNE_CLOCK = rx("पौने\\s*(\\d{1,2})\\s*(?=बजे|baje)");
    static final Pattern DEDH_CLOCK = rx("डेढ़\\s*(?=बजे|baje)");
    static final Pattern DHAI_CLOCK = rx("ढाई\\s*(?=बजे|baje)");

    static final Pattern BAJKAR_CLOCK = rx("(\\d{1,2})\\s*बजकर\\s*(\\d{1,2})(?:\\s*(?:मिनट|मिनिट))?");
    static final Pattern BAJNE_CLOCK = rx("(\\d{1,2})\\s*बजने\\s*में\\s*(\\d{1,2})\\s*(?:मिनट|मिनिट)");
    static final Pattern OCLOCK = rx("(\\d{1,2})\\s*o'?clock");
    static final List<String> EN_HOUR_WORDS = new ArrayList<>();
    static final List<String> EN_MINUTE_WORDS = new ArrayList<>();
    static {
        EN_HOUR_WORDS.addAll(Arrays.asList(EN_ONES)); EN_HOUR_WORDS.addAll(Arrays.asList("ten", "eleven", "twelve"));
        for (Map.Entry<String, Integer> e : NUMWORDS.entrySet())
            if (e.getValue() >= 10 && e.getValue() <= 59 && e.getKey().matches("[a-z ]+")) EN_MINUTE_WORDS.add(e.getKey());
    }
    static final Pattern PAST_TO = rx("(half past|quarter past|quarter to)\\s+(\\d{1,2}|" + alt(EN_HOUR_WORDS) + ")" + NOT_WORD_AFTER);
    static final Pattern HOUR_MIN = rx(NOT_WORD_BEFORE + "(\\d{1,2}|" + alt(EN_HOUR_WORDS) + ")\\s+(\\d{2}|" + alt(EN_MINUTE_WORDS) + ")" + NOT_WORD_AFTER);
    static Integer hourOf(String x) { try { return Integer.valueOf(x); } catch (Exception e) { return NUMWORDS.get(x); } }
    static String hourMinWords(String s) {
        return replaceAll(HOUR_MIN, s, m -> {
            Integer h = hourOf(m.group(1)); Integer mm;
            try { mm = Integer.valueOf(m.group(2)); } catch (Exception e) { mm = NUMWORDS.get(m.group(2).replace('-', ' ')); }
            if (h != null && mm != null && h >= 0 && h <= 23 && mm >= 0 && mm <= 59) return h + ":" + String.format("%02d", mm);
            return m.group();
        });
    }
    static String clockPhrases(String s) {
        String t = replaceAll(BAJKAR_CLOCK, s, m -> m.group(1) + ":" + String.format("%02d", Integer.parseInt(m.group(2))) + " बजे");
        t = replaceAll(BAJNE_CLOCK, t, m -> {
            int n = Integer.parseInt(m.group(1)), left = Integer.parseInt(m.group(2));
            return (left >= 1 && left <= 59) ? (n <= 1 ? 12 : n - 1) + ":" + String.format("%02d", 60 - left) + " बजे" : m.group();
        });
        t = replaceAll(OCLOCK, t, m -> m.group(1) + " बजे");
        t = replaceAll(PAST_TO, t, m -> {
            Integer n = hourOf(m.group(2));
            if (n == null) return m.group();
            if (m.group(1).equals("half past")) return n + ":30";
            if (m.group(1).equals("quarter past")) return n + ":15";
            return (n <= 1 ? 12 : n - 1) + ":45";
        });
        t = replaceAll(SADHE_CLOCK, t, m -> m.group(1) + ":30 ");
        t = replaceAll(SAVA_CLOCK, t, m -> m.group(1) + ":15 ");
        t = replaceAll(PAUNE_CLOCK, t, m -> { int n = Integer.parseInt(m.group(1)); return (n <= 1 ? 12 : n - 1) + ":45 "; });
        t = DEDH_CLOCK.matcher(t).replaceAll("1:30 ");
        t = DHAI_CLOCK.matcher(t).replaceAll("2:30 ");
        return t;
    }
    static String replaceAll(Pattern p, String s, java.util.function.Function<Matcher, String> f) {
        Matcher m = p.matcher(s); StringBuilder sb = new StringBuilder(); int last = 0;
        while (m.find()) { sb.append(s, last, m.start()).append(f.apply(m)); last = m.end(); }
        return sb.append(s.substring(last)).toString();
    }
    static double unitSeconds(String u) {
        if (u.startsWith("से") || u.startsWith("सै") || u.startsWith("sec")) return 1.0;
        if (u.startsWith("मि") || u.startsWith("min")) return 60.0;
        return 3600.0;
    }

    static Integer seconds(String s0) {
        double[] total = {0}; boolean[] any = {false};
        String s = replaceAll(FRAC, s0, m -> {
            String w = m.group(1);
            Double n = m.group(2) == null ? null : Double.valueOf(m.group(2));
            Double v;
            if (w.equals(W_SADHE)) v = n == null ? null : n + 0.5;
            else if (w.equals(W_PAUNE)) v = n == null ? null : n - 0.25;
            else if (w.equals(W_SAVA)) v = n == null ? 1.25 : n + 0.25;
            else v = n == null ? WHOLE_FRACS.get(w) : null;
            if (v != null) { total[0] += v * unitSeconds(m.group(3)); any[0] = true; return " "; }
            return m.group();
        });
        Matcher m = DURATION.matcher(s);
        while (m.find()) { any[0] = true; total[0] += Long.parseLong(m.group(1)) * unitSeconds(m.group(2)); }
        if (!any[0] && has(HALF_HOUR, s)) { total[0] = 1800; any[0] = true; }
        return (any[0] && total[0] >= 1 && total[0] <= 86400) ? (int) Math.round(total[0]) : null;
    }

    static String alarm(String s) {
        Matcher m = CLOCK.matcher(hourMinWords(DURATION.matcher(s).replaceAll(" ")));
        if (!m.find()) return null;
        int h = Integer.parseInt(m.group(1));
        int min = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        String marker = m.group(3) == null ? "" : m.group(3);
        boolean pm = marker.startsWith("p"), am = marker.startsWith("a");
        if (h > 23 || min > 59 || ((pm || am) && (h < 1 || h > 12))) return null;
        boolean morning = has(rx("सुबह|सवेरे|सबेरे|morning|तड़के"), s), noon = has(Pattern.compile("दोपहर|afternoon|noon"), s);
        boolean evening = has(Pattern.compile("शाम|evening"), s), night = has(Pattern.compile("रात|night"), s);
        int hour = h; boolean sure = true;
        if (h > 12) {}
        else if (pm) { if (h < 12) hour = h + 12; }
        else if (am) { if (h == 12) hour = 0; }
        else if (morning) { if (h == 12) hour = 0; }
        else if (noon) { hour = h == 12 ? 12 : (h >= 1 && h <= 6) ? h + 12 : h; }
        else if (evening) { if (h < 12) hour = h + 12; }
        else if (night) { hour = h == 12 ? 0 : h >= 6 ? h + 12 : h; }
        else if (h == 0) {}
        else sure = false;
        return "alarm:" + hour + ":" + String.format("%02d", min) + (sure ? "" : "?confirm");
    }

    static Boolean onOff(String s) { boolean on = has(ON, s), off = has(OFF, s); return on == off ? null : on; }

    static String openApp(String s) {
        Matcher m = OPEN_POST.matcher(s); String raw = null;
        if (m.find()) raw = m.group(1); else { Matcher m2 = OPEN_PRE.matcher(s); if (m2.find()) raw = m2.group(1); }
        if (raw == null) return null;
        List<String> words = new ArrayList<>();
        for (String w : raw.split(" ")) if (!w.isBlank() && !FILLER.contains(w)) words.add(w);
        if (words.isEmpty() || words.size() > 3) return null;
        for (String w : words) if (NOT_AN_APP.contains(w)) return null;
        String name = String.join(" ", words);
        if (name.length() < 2 || name.chars().allMatch(Character::isDigit)) return null;
        return "open:" + name;
    }

    static String parse(String text) {
        String s0 = norm(text);
        if (s0.isEmpty() || s0.length() > 120) return null;
        if (has(NEG, s0) || has(QUESTION, s0)) return null;
        boolean t = has(TIMER_WORD, s0), a = has(ALARM_WORD, s0), f = has(TORCH_WORD, s0), d = has(DND_WORD, s0);
        int cnt = (t ? 1 : 0) + (a ? 1 : 0) + (f ? 1 : 0) + (d ? 1 : 0);
        if (cnt > 1) return null;
        String s = clockPhrases(numWords(s0));
        if (t) { Integer x = seconds(s); return x == null ? null : "timer:" + x; }
        if (a) { Integer x = seconds(s); if (x != null && has(LATER, s0)) return "timer:" + x; return alarm(s); }
        if (f) { Boolean o = onOff(s0); return o == null ? null : "torch:" + (o ? "on" : "off"); }
        if (d) { Boolean o = onOff(s0); return o == null ? null : "dnd:" + (o ? "on" : "off"); }
        return openApp(s0);
    }

    public static void main(String[] args) {
        String[][] cases = {
            {"सैंतालीस मिनट का टाइमर", "timer:2820"}, {"इक्कीस मिनट का टाइमर", "timer:1260"}, {"नब्बे सेकंड का टाइमर", "timer:90"},
            {"अड़तालीस सेकंड का टाइमर", "timer:48"}, {"thirty seven minutes timer", "timer:2220"}, {"forty-five seconds timer", "timer:45"},
            {"निन्यानवे सेकंड का टाइमर", "timer:99"}, {"पचपन मिनट का टाइमर", "timer:3300"},
            {"alarm at seven thirty", "alarm:7:30?confirm"}, {"alarm seven thirty am", "alarm:7:30"},
            {"set alarm for six forty five pm", "alarm:18:45"}, {"alarm 7 30", "alarm:7:30?confirm"},
            {"alarm half past seven", "alarm:7:30?confirm"}, {"alarm half past seven pm", "alarm:19:30"},
            {"wake me quarter past six", "alarm:6:15?confirm"}, {"quarter to eight alarm", "alarm:7:45?confirm"},
            {"quarter to one am alarm", "alarm:0:45"}, {"seven o'clock alarm", "alarm:7:00?confirm"}, {"alarm 7 oclock", "alarm:7:00?confirm"},
            {"सात बजकर तीस मिनट पर अलार्म", "alarm:7:30?confirm"}, {"सुबह सात बजकर दस मिनट पर जगा दो", "alarm:7:10"},
            {"सात बजकर तीस पर अलार्म", "alarm:7:30?confirm"}, {"सात बजने में दस मिनट पर अलार्म", "alarm:6:50?confirm"},
            {"शाम को सात बजने में पाँच मिनट पर अलार्म", "alarm:18:55"}, {"alarm 6 15 minutes later", "timer:900"},
            {"पाँच मिनट का टाइमर", "timer:300"}, {"पांच मिनट का टाइमर", "timer:300"}, {"दस सेकंड का टाइमर", "timer:10"},
            {"एक घंटे का टाइमर", "timer:3600"}, {"five minute timer", "timer:300"}, {"twenty five minutes timer", "timer:1500"},
            {"set a timer for a minute", "timer:60"}, {"set a timer for an hour", "timer:3600"},
            {"डेढ़ घंटे का टाइमर", "timer:5400"}, {"ढाई घंटे का टाइमर", "timer:9000"}, {"सवा घंटे का टाइमर", "timer:4500"},
            {"पौन घंटे का टाइमर", "timer:2700"}, {"साढ़े तीन घंटे का टाइमर", "timer:12600"}, {"पौने दो घंटे का टाइमर", "timer:6300"},
            {"आधा घंटा टाइमर", "timer:1800"}, {"आधे घंटे का टाइमर", "timer:1800"}, {"सवा 2 घंटे का टाइमर", "timer:8100"},
            {"सुबह छह बजे का अलार्म", "alarm:6:00"}, {"साढ़े पाँच बजे का अलार्म", "alarm:5:30?confirm"},
            {"सुबह साढ़े पाँच बजे जगा दो", "alarm:5:30"}, {"सवा सात बजे का अलार्म", "alarm:7:15?confirm"},
            {"पौने आठ बजे का अलार्म", "alarm:7:45?confirm"}, {"शाम पौने सात बजे अलार्म", "alarm:18:45"},
            {"डेढ़ बजे का अलार्म", "alarm:1:30?confirm"}, {"ढाई बजे दोपहर का अलार्म", "alarm:14:30"},
            {"दो बजे दोपहर का अलार्म", "alarm:14:00"}, {"सुबह दो बजे जगा दो", "alarm:2:00"},
            {"दस मिनट बाद जगा दो", "timer:600"}, {"दो घंटे बाद उठा दो", "timer:7200"}, {"डेढ़ घंटे बाद उठा देना", "timer:5400"},
            {"जगा दो", null}, {"टॉर्च बंद कर दो", "torch:off"}, {"यूट्यूब खोल दो", "open:यूट्यूब"}, {"टाइमर बंद कर दो", null},
            {"टॉर्च जलाओ और पाँच मिनट का टाइमर", null}, {"seven am alarm", "alarm:7:00"}, {"alarm at five pm", "alarm:17:00"},
            {"चार बजे का अलार्म", "alarm:4:00?confirm"}, {"एक बजे जगा दो", "alarm:1:00?confirm"}, {"दो बजे", null},
            {"5 मिनट का टाइमर", "timer:300"}, {"५ मिनट का टाइमर", "timer:300"}, {"5 मिनिट का टाइमर", "timer:300"},
            {"2 घंटे का टाइमर", "timer:7200"}, {"30 सैकंड का टाइमर", "timer:30"}, {"30 सेकंड का टाइमर", "timer:30"},
            {"आधे घंटे का टाइमर", "timer:1800"}, {"set a timer for 10 minutes", "timer:600"}, {"1 hour timer", "timer:3600"},
            {"सुबह 6:30 का अलार्म", "alarm:6:30"}, {"कल 6 बजे का अलार्म", "alarm:6:00?confirm"}, {"सुबह 6 बजे का अलार्म", "alarm:6:00"},
            {"शाम 7 बजे का अलार्म", "alarm:19:00"}, {"रात 12 बजे का अलार्म", "alarm:0:00"}, {"alarm at 6:30 pm", "alarm:18:30"},
            {"set alarm 7 am", "alarm:7:00"}, {"set alarm 6 amazing", "alarm:6:00?confirm"}, {"अलार्म 5", "alarm:5:00?confirm"},
            {"10 मिनट बाद जगा दो", "timer:600"}, {"wake me in 10 minutes", "timer:600"}, {"कल सुबह 7 बजे उठा देना", "alarm:7:00"},
            {"१० मिनट में उठा दो", "timer:600"}, {"alarm 14:30", "alarm:14:30"},
            {"टॉर्च जलाओ", "torch:on"}, {"टॉर्च बंद करो", "torch:off"}, {"टॉर्च जलाओ।", "torch:on"}, {"torch on", "torch:on"},
            {"flashlight off", "torch:off"}, {"टॉर्च मत जलाओ", null}, {"टॉर्च कैसे जलाते हैं", null},
            {"टॉर्च जलाओ और 5 मिनट का टाइमर", null}, {"टॉर्च", null}, {"टॉर्च चालू बंद", null},
            {"डू नॉट डिस्टर्ब चालू करो", "dnd:on"}, {"dnd off", "dnd:off"},
            {"यूट्यूब खोलो", "open:यूट्यूब"}, {"यूट्यूब खोलो।", "open:यूट्यूब"}, {"open youtube", "open:youtube"}, {"open youtube.", "open:youtube"},
            {"व्हाट्सएप ऐप खोलो", "open:व्हाट्सएप"}, {"यूट्यूब को खोलो", "open:यूट्यूब"}, {"यूट्यूब चलाओ", "open:यूट्यूब"},
            {"इसे खोलो", null}, {"मुझे यह लेख पढ़ना है इसे खोलो", null}, {"मौसम कैसा है", null}, {"5", null}, {"1234", null},
            {"टाइमर लगाओ", null}, {"10 मिनट का अलार्म", null}, {"alarm timer 5 minute", null}, {"क्या टाइमर लगा दोगे 5 मिनट", null},
            {"टाइमर ऐप खोलो", null}, {"फ़ोन चालू करो", null}, {"", null}, {"hello", null},
            {"\u0924\u0921\u093c\u0915\u0947 5 बजे अलार्म", "alarm:5:00"}, {"\u0924\u095c\u0915\u0947 5 बजे अलार्म", "alarm:5:00"},
            {"\u092b\u093c\u094d\u0932\u0948\u0936\u0932\u093e\u0907\u091f चालू", "torch:on"}, {"\u092b\u093c\u094d\u0932\u0948\u0936\u0932\u093e\u0907\u091f चालू".replace("\u092b\u093c", "\u095e"), "torch:on"},
        };
        int bad = 0;
        for (String[] c : cases) {
            String got = parse(c[0]);
            boolean ok = Objects.equals(got, c[1]);
            if (!ok) bad++;
            System.out.println((ok ? "ok   " : "FAIL ") + c[0] + "  ->  " + got + (ok ? "" : "   (expected " + c[1] + ")"));
        }
        System.out.println(cases.length + " cases, " + bad + " failed");
        System.exit(bad == 0 ? 0 : 1);
    }
}
