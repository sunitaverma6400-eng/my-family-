# Changelog

## M24 — 🧰 9 नए औज़ार: जगह, मौसम, रास्ता, कैलेंडर, संपर्क, क्लिपबोर्ड, बैटरी, हिसाब, रूटीन (app 1.15.0 / code 38; **relay m24**)

**Kotlin यहाँ compile नहीं हुआ।** पहली जाँच GitHub Actions build, फिर फ़ोन।
**⚠ इस बार relay भी बदला है** (`tools.json`, `tools.py`, `toolpolicy.py`, `contract.py`): Render पर redeploy कीजिए, वरना AI नए औज़ार माँगेगा ही नहीं। जाँच: `/health` में version `m24` दिखे।

औज़ार अब **49** (पहले 40)। सब 🧰 स्क्रीन में अपनी श्रेणी में हैं और चैट/बबल में बोलकर भी चलते हैं।

| औज़ार | क्या करता है | जोखिम |
|---|---|---|
| `get_location` 📍 | अभी का पता, निर्देशांक, घर से दूरी | 🔴 हर बार पूछता है (जगह AI तक जाती है) |
| `weather` 🌦 | अभी का तापमान, नमी, हवा, 1-3 दिन का अनुमान, बारिश की संभावना | 🟢 |
| `navigate` 🗺 | Google Maps में रास्ता (गाड़ी/पैदल/बस/साइकिल) | 🟢 (चलना शुरू आप दबाते हैं) |
| `read_calendar` 📅 | आज / कल / अगले 7 दिन के कार्यक्रम (सिर्फ़ पढ़ना) | 🟢 |
| `find_contact` 👤 | नाम से नंबर ढूँढना (5 तक) | 🔴 हर बार पूछता है |
| `read_clipboard` 📋 | कॉपी किया पाठ; OTP/कार्ड जैसे नंबर छिपाकर | 🔴 हर बार पूछता है |
| `battery_status` 🔋 | %, चार्जर, तापमान, कब तक भरेगी / कब तक चलेगी | 🟢 |
| `calculate` 🧮 | गणित (+ - × ÷ ^ % sqrt), "20% of 500", "500 + 10%", इकाइयाँ (लंबाई, वज़न, आयतन, समय, डेटा, रफ़्तार, क्षेत्रफल, तापमान) | 🟢 |
| `routine` ✨ | एक नाम से कई काम: `good_night`, `good_morning`, `focus`, `meeting`, `movie`, `reset`; या `custom` (AI 1-6 हल्के औज़ार जोड़ता है) | 🟢 |

**किसे क्या मिला:** Jarvis और Friday को सारे 9; Edith को जगह/मौसम/बैटरी/हिसाब; Dum-E और U को बैटरी/हिसाब/क्लिपबोर्ड; Ultron (लेवल 2+) को बैटरी/हिसाब; Vision को हिसाब; Karen को मौसम। निजी चीज़ें (जगह, कैलेंडर, संपर्क, क्लिपबोर्ड, रूटीन) Vision/Karen/Ultron को नहीं।

### सुरक्षा के नियम (वही पुराने, कोई ढील नहीं)
- 🔴 औज़ार हर बार पूछते हैं; जोखिम ऐप के कोड में तय है (`M24Tools.RISK`), relay या AI के कहने से घटता नहीं।
- **रूटीन के हर क़दम से `Tools.plan()` गुज़रता है।** जिस क़दम को "हाँ" चाहिए वह चुपचाप **छोड़ दिया जाता है**। relay सिर्फ़ ये हल्के औज़ार जोड़ने देता है: अलार्म, टाइमर, याद, DND, आवाज़, चमक, टॉर्च, मीडिया, ऐप खोलना (वह भी सबसे आख़िर में)। SMS, कॉल, फ़ाइल हटाना आदि रूटीन में आ ही नहीं सकते।
- क्लिपबोर्ड: OTP/कार्ड जैसे नंबर `AgentAccessibilityService.redact()` से छिपते हैं।
- मौसम `open-meteo.com` से आता है (कोई key नहीं)। शहर न बताएँ तो फ़ोन की जगह **~1 किमी तक गोल करके** भेजी जाती है; शहर बताएँ तो सिर्फ़ शहर का नाम।

### जानी-समझी सीमाएँ (ईमानदारी से)
- **करेंसी नहीं:** भाव रोज़ बदलते हैं; `calculate` मना करके "खोजकर बताओ" का रास्ता बताता है।
- **क्लिपबोर्ड:** Android 10+ में तभी पढ़ा जा सकता है जब Stark Family स्क्रीन पर खुला हो, इसलिए 🧰 स्क्रीन से चलाइए; बबल से अक्सर "ख़ाली" आएगा।
- **जगह / कैलेंडर / संपर्क** की अनुमति पहले Setup में दीजिए; न हो तो औज़ार साफ़ बताता है कि कौन-सी चाहिए।
- **बैटरी "कितनी देर चलेगी":** PowerGuard के नमूनों (करीब 45 मिनट बिना चार्ज) से अंदाज़ा; पहले कुछ देर "अभी नहीं बता सकता" आएगा।
- **कैलेंडर "पूरा दिन" वाले कार्यक्रम** कुछ कैलेंडर ऐप में दिन के किनारे पर खिसक सकते हैं (Android इन्हें UTC में रखता है)।
- **रूटीन के नाम फ़िलहाल पहले से तय हैं** (6 + AI का `custom`); अपने रूटीन सहेजने की स्क्रीन नहीं है। फ़ोन के DND की अनुमति न हो तो `good_night` में DND वाला क़दम "अनुमति चाहिए" बताएगा, बाक़ी चलेंगे।
- **ऑफ़लाइन (बिना-AI) आदेश** (`OfflineIntent`) अभी इन 9 औज़ारों को नहीं जानते; ये 🧰 स्क्रीन से या AI के रास्ते से चलते हैं।

### जाँच जो यहाँ हो सकी
- relay: 333 tests पास (324 पुराने + 9 नए `test_m24.py`: 49 औज़ार, जोखिम, हर औज़ार के arguments, रूटीन के नियम, किरदारों की अनुमतियाँ)।
- `tools/offline_check/calc24_check.py`: `Calculate.kt` का Python mirror, 51 वाक्य पास; इकाई-तालिका सीधे Kotlin फ़ाइल से पढ़कर जाँची (41 पंक्तियाँ, 132 नाम, कोई दोहराव नहीं)।
- कैटलॉग (`tools_catalog.json`) और `relay/config/tools.json` के 49 नाम मेल खाते हैं; श्रेणियाँ बिना बिखरे एक साथ हैं (स्क्रीन शीर्षक तभी ठीक बनाती है)।

### फ़ोन पर जाँचिए
1. Render पर relay redeploy, फिर `/health` में `m24`।
2. APK लगाइए। 🏠 > 🧰: **49 औज़ार**, खोज-पट्टी में "मौसम" लिखिए।
3. 🧮 `calculate`: `12*15+3` (183), `20% of 500` (100), `5 km to miles` (3.1069), `72 f to c` (22.2222), `100 usd to inr` (करेंसी वाली सलाह)।
4. 🌦 `weather`: शहर "Pune" भरिए; फिर ख़ाली छोड़िए (स्थान की अनुमति हो तो यहाँ का मौसम)।
5. 🔋 `battery_status`: चार्ज पर "पूरी भरने में", बिना चार्ज पर ख़र्च का अंदाज़ा।
6. 📅 `read_calendar`: आज / कल / week। कोई न हो तो "कोई कार्यक्रम नहीं है"।
7. 🗺 `navigate`: "Pune station" > Maps खुले, रास्ता भरा हुआ।
8. 🔴 `get_location`, `find_contact`, `read_clipboard`: दबाने पर पहले "पुष्टि" का डायलॉग आए। क्लिपबोर्ड के लिए कोई OTP कॉपी करके देखिए कि छिपता है।
9. ✨ `routine`: `good_night` (DND/चमक/आवाज़), फिर `reset` से वापस। बबल में बोलिए "सोने का रूटीन चला दो" और "मीटिंग मोड लगा दो"।

**कुछ गड़बड़ हो तो भेजिए:** GitHub Actions का build log (Kotlin error हो तो उसकी लाइन), या 🧰 में उस औज़ार का screenshot। संभावित जगहें: `M24Tools.kt` (Geocoder/Fused location की types), `Calculate.kt`।

## M23 — 🧰 औज़ार स्क्रीन: सारे 40 औज़ार एक जगह (app 1.14.0 / code 37)

**Kotlin यहाँ compile नहीं हुआ।** पहली जाँच GitHub Actions build, फिर फ़ोन।

- **कहाँ:** 🏠 डैशबोर्ड के नीचे चौड़ा टाइल "🧰 सारे औज़ार: देखिए और सीधे चलाइए"।
- **क्या दिखता है:** 6 श्रेणियाँ (⏰ समय, 📱 फ़ोन नियंत्रण, 💬 कॉल/संदेश, 📁 फ़ाइलें, 🧠 याददाश्त/नियम, 🔎 खोज/एजेंट), हर औज़ार का हिंदी नाम, काम, 🟢/🔴 जोखिम, कौन-से किरदार के पास है, और खोज-पट्टी।
- **कैसे चलता है:** 34 औज़ार "▶ सीधा" (फ़ॉर्म भरकर यहीं से), 3 "💬 चैट" (नियम सिखाना, इंटरनेट खोज, परिवार से पूछना: बटन चैट में वाक्य भेज देता है), 3 "🫧 बबल" (स्क्रीन-काम, ऐप के अंदर खोज, काम सौंपना: बबल खोलकर बोलने का वाक्य दिखाता है)।
- **सुरक्षा वही:** सीधे चलाने पर भी `Tools.plan()` और वही पुष्टि का नियम: 14 🔴 औज़ार (कॉल, SMS, फ़ाइल हटाना, नोटिफ़िकेशन आदि) हर बार "पुष्टि" पूछते हैं; अनुमतियाँ पहले जैसी।
- सूची `assets/tools_catalog.json` में (relay/config/tools.json से बनी)। पढ़ने के लिए `docs/TOOLS.md` में पूरी तालिका।

### फ़ोन पर जाँचिए
1. 🏠 > 🧰 खोलिए: 40 औज़ार, 6 श्रेणियाँ। खोज-पट्टी में "अलार्म" लिखिए।
2. "टाइमर": कार्ड दबाइए > सेकंड भरिए > ▶ चलाइए।
3. "फ़ाइल हटाओ": ▶ दबाने पर पहले पुष्टि का डायलॉग आना चाहिए।


## M22i — Edith और Friday का चेहरा हर जगह दिखे (app 1.13.8 / code 36)

- **कारण (आपके screenshot से):** चैट-हेडर, बबल और पैनल में गोल छल्ले (rings) दिख रहे थे। ऐप सूची/बबल में हल्का रूप ही चलाती है, और फ़ोन 17% बैटरी पर था, तब auto-quality असली 3D (GPU) को ख़ुद घटा देती है। इसलिए 3D मॉडल कभी चला ही नहीं।
- **हल:** `assets/faces/edith.png` और `friday.png`, यानी आपके ही `.glb` से बने चेहरे के चित्र। जब "रियल 3D" चुना हो और लाइव 3D न चल रहा हो (सूची, बबल, हेडर, कम बैटरी, धीमा फ़ोन), तब यही चेहरा गोल फ्रेम में दिखता है (बोलते समय हल्का धड़कता है)। लगभग बिना बैटरी ख़र्च।
- Edith और Friday अब डिफ़ॉल्ट में "रियल 3D" पर हैं (🎨 में किरदार के हिसाब से बदल सकते हैं)।
- लाइव 3D (चलता-फिरता मॉडल) बड़े "MAIN" दृश्य में तभी चलेगा जब बैटरी/फ़ोन ठीक हो। फ़ोन चार्ज पर लगाकर देखिए।
- Friday का चित्र मूल (बिना घटाए) मेश से बना है: चेहरे के छेदों में लाल चमकती रेखाएँ और जामुनी hair-wires मॉडल का हिस्सा हैं।


## M22h — Edith और Friday का चेहरा दिखे (app 1.13.7 / code 35)

- **कारण 1 (Edith + Friday):** पूरा बदन/पूरे बाल एक छोटे गोले में फ़िट होते थे, इसलिए चेहरा बिंदु जितना दिखता था। अब `Filament3D.kt` में `FOCUS` तालिका: edith को सिर+कंधे पर, friday को चेहरे+बालों पर ज़ूम (मॉडल की इकाइयों में केंद्र/ऊँचाई)। फ़ाइल में Edith का चेहरा सही निकला (पीली आँखें, सफ़ेद बाल, textures चालू): CPU-render से जाँचा।
- **कारण 2 (Friday):** मूल मॉडल के चेहरे में आँखों की पट्टी पर छेद हैं, जिन्हें चमकती लाल रेखाएँ (`Lines`, emissive ×6.4) भरती हैं। मेरे पिछले संस्करण में emissive की ताक़त (strength) गिर गई थी, इसलिए रेखाएँ बुझी और चेहरा टूटा दिखता था। अब ताक़त सीधे जोड़ दी (रेखाएँ ×6.4, `metall` ×10)।
- Friday का चेहरा 38k से 60k त्रिभुज, लाल रेखाएँ 7k से 15k। कुल ~110k त्रिभुज, 2.9 MB।
- अगर ज़ूम कम/ज़्यादा लगे: `FOCUS` में `h` बदलिए (छोटा h = ज़्यादा ज़ूम) और `y` (ऊपर/नीचे)।


## M22g — build fix: Filament 1.51.5 Maven पर है ही नहीं (app 1.13.6 / code 34)

- **Error (GitHub Actions log):** `Could not find com.google.android.filament:filament-android:1.51.5` / `gltfio-android:1.51.5`, यानी वह version Maven Central/Google पर प्रकाशित नहीं है।
- **Fix:** दोनों dependency `1.52.0` पर (यह version Maven Central पर मौजूद है और 1.51 वाले API के सबसे क़रीब है)। बाक़ी कुछ नहीं बदला।
- अगर अगला build Kotlin error दे (जैसे `a.instance.animator`), तो नया log भेजिए।


## M22f — Edith और Friday के असली मॉडल + animation: बोलते हुए और काम करते हुए (app 1.13.5 / code 33; relay m21d)

**Kotlin यहाँ compile नहीं हुआ।** पहली जाँच GitHub Actions build, फिर फ़ोन। अगर `Filament3D.kt` की `a.instance.animator` वाली लाइन पर error आए, तो उसे `a.animator` कर दीजिए।

- **Edith = `cyber_girl.glb`:** दो नक़ल (copy) और 15 × 2048px textures थे (27 MB)। अब एक कंकाल, textures 1024/512px JPEG, 13k त्रिभुज: **3.1 MB**। मूल `Idle2` को `Idle` बनाया (हिलना-डुलना) और दो नई animations बनाईं: **Talk** (सिर हिलाना/घुमाना, दाएँ हाथ से इशारे) और **Work** (दोनों हाथ आगे कीबोर्ड-ऊँचाई पर, सिर झुका, उँगलियाँ टैप)। हर pose का CPU-skinning से परीक्षण किया।
- **Friday = `robot_girl_with_hair_wires.glb`:** 29 MB / 7.3 लाख त्रिभुज था। अब **2.6 MB / 93k त्रिभुज**: चेहरा 38k तक सरल, hair-wires की लड़ियाँ चुनकर 36k। यह सिर (bust) है, बिना हाथ-पाँव और बिना कंकाल का, इसलिए animation गर्दन के घुमाव और wires के लहराने की है: Idle, **Talk** (सिर हिलना + wires का झूमना), **Work** (सिर झुकाकर स्कैन करता सा घूमना)।
- **ऐप:** `Filament3D.kt` अब animations नाम से चलाता है: आवाज़ आते ही Talk (रुकने के बाद 0.5 सेकंड बनी रहती है), वरना किरदार व्यस्त हो तो Work, वरना Idle। बिना animation वाले मॉडल पहले जैसे।
- बाक़ी 6 किरदार अभी हॉलोग्राम-इंसान हैं (बिना animation)। पिछले मॉडल `tools/models_hologram/` में सुरक्षित। credits: `docs/MODEL_CREDITS.md`।

### सीमाएँ (ईमानदारी से)
- चेहरे में **होंठ/जबड़े की animation नहीं** (मॉडल में morph targets/jaw bone नहीं): "बोलना" = सिर, कंधे और हाथों की हरकत है, होंठ नहीं हिलते।
- Friday के हाथ ही नहीं हैं, इसलिए "काम" = स्कैन/प्रोसेस जैसा सिर-झुकाव।
- Friday के पारदर्शी hair-wires (alpha) कमज़ोर फ़ोन पर धीमे हो सकते हैं। धीमा लगे तो 🎨 में fps घटाइए या "कम हलचल"।

### फ़ोन पर जाँचिए
1. 🎨 > Realistic 3D: Edith और Friday असली मॉडल दिखें (रंग/textures सही)।
2. चैट में किरदार से बुलवाइए (🔊 आवाज़): बोलते समय सिर/हाथ चलें; सोचते समय "Work" pose।
3. अगर मॉडल बहुत बड़ा/छोटा/उल्टा दिखे तो बताइए (अनुमान: bounding-box की फ़िट)।

## M22e — 8 hologram-insaan 3D मॉडल (app 1.13.4 / code 32; relay m21d)

**Kotlin बदला नहीं, सिर्फ़ `.glb` बदले** (Filament पहले जैसा चलाता है)। फिर भी APK नया बनाइए।

- `assets/models/` के 8 `.glb` अब **हॉलोग्राम इंसान** हैं: पारदर्शी चमकता शरीर (सिर, गर्दन, धड़, बाँहें, टाँगें), चमकती रेखाएँ, आँखें और सीने का core, पैरों के नीचे holo-platform। हर किरदार अपने रंग में: Ultron लाल (चौड़े कंधे + काँटों का ताज), Jarvis नीला (पीछे रिंग), Friday फ़िरोज़ी, Vision जामुनी (कोणीय/crystal), Karen गुलाबी (पंख), Edith चाँदी (ढाल), Dum-E/U बड़े सिर वाले छोटे रोबोट।
- हर फ़ाइल ~0.4 MB (~20k त्रिभुज), पारदर्शी (alpha-blend) सामग्री।
- पुराने प्रतीक-मॉडल `tools/models_symbols/` में सुरक्षित। दोनों `tools/gen_*.py` से दोबारा बनते हैं।
- **सीमा (ईमानदारी से):** यह photo-real चेहरा/त्वचा/कपड़े नहीं है, hologram शैली है। असली इंसानी चेहरे के लिए image-to-3D tool (`docs/GLB_PROMPTS.md`) और वही `.glb` नाम। मॉडल में animation नहीं; ऐप उसे हल्का घुमाता/फुलाता है। पारदर्शी सामग्री कुछ कमज़ोर फ़ोन पर Filament में हल्की धुँधली/क्रम में गड़बड़ दिख सकती है; ऐसा हो तो बताइए।

### फ़ोन पर जाँचिए
1. 🎨 > किरदारों का रूप > रियल 3D: हर किरदार का हॉलोग्राम इंसान; Ultron लाल।
2. Command Center की 🧊 पंक्ति में Filament "चालू" दिखे; फ़्रेम धीमे हों तो "कम हलचल" या स्टाइलिश रूप।

## M22d — Family Room holo-column, Command Center waveform, Chat header (app 1.13.3 / code 31; relay m21d)

**Kotlin यहाँ compile नहीं हुआ।** पहली जाँच GitHub Actions build, फिर फ़ोन।

- नया `Stage3D.kt`: `HoloColumn` (काँच का होलो-स्तंभ: ऊपर चमकती रिंग, ऊपर उठती scan-लाइनें, 3-रिंग आधार पर घूमता चाप) और `WaveBars` (आवाज़ जैसी पट्टियाँ)।
- **Family Room:** बीच में होलो-स्तंभ, उसमें बोलने वाले किरदार का प्रतीक (बोलने वाला बदले तो प्रतीक बदलता है); सिर्फ़-चैट मोड में सीन चल रहा हो तो नहीं दिखता।
- **Command Center:** OMNI-CORE के दोनों तरफ़ waveform; माइक सुन रहा हो तो तेज़, kill switch पर लाल।
- **Chat header:** 3D-झुकता अवतार + नाम + "● <किरदार> ऑनलाइन / सोच रहा है / रुका"।
- `docs/GLB_PROMPTS.md`: 8 किरदारों के असली-जैसे इंसानी 3D मॉडल बनवाने के prompts (Meshy/Tripo/Blender)।
- जान-बूझकर नहीं बनाया: Family Room के Voice Chat / Video Call / Invite बटन और Quick Create: इनके पीछे अभी कोई असली function नहीं है (ऐप "जो बटन दिखे वह असली करे" नियम पर चलता है)।

### फ़ोन पर जाँचिए
1. Family Room: बीच में होलो-स्तंभ और किरदार का प्रतीक; सीन चलाइए तो बोलने वाले का प्रतीक बदले।
2. Command Center: core के दोनों तरफ़ bars; माइक चालू करने पर तेज़।
3. Chat: ऊपर अवतार और "ऑनलाइन" स्थिति; जवाब आते समय "सोच रहा है…"।


## M22c — हर screen पर 3D depth + 8 किरदारों के असली .glb मॉडल (app 1.13.2 / code 30; relay m21d)

**Kotlin यहाँ compile नहीं हुआ।** पहली जाँच GitHub Actions build, फिर फ़ोन।

- **हर screen पर 3D:** `StarkBackdrop` में अब tilt-parallax परतें और holo-floor हैं, इसलिए Chat, Family Room, Command Center, Tower, Memory, Security, Skills, Rules, Settings सब में दिखते हैं। हर `glass` कार्ड को हल्का perspective-tilt मिला (Dashboard/किरदार-home के टाइल पर और ज़्यादा)। "कम हलचल"/effects बंद पर सब स्थिर।
- **8 `.glb` मॉडल** `assets/models/` में (Filament इन्हें GPU से चलाता है): Jarvis globe+orbits, Friday rings+bars, Ultron gem, Vision crystal, Karen lotus, Dum-E helmet, U letter, Edith shield+lock; PBR + चमकने वाला (emissive) हिस्सा किरदार के रंग में। 0.4 से 175 KB। `tools/gen_models.py` से दोबारा बनते हैं।
- सीमा: ये stylized प्रतीक हैं, फ़ोटो जैसे इंसानी मॉडल नहीं। बेहतर `.glb` उसी नाम से रखने पर वह इनकी जगह ले लेगा। मॉडल में animation नहीं।
- सीमा: Chat/Room/Command Center का *layout* (पिक्चर जैसा नया ढाँचा) नहीं बदला, सिर्फ़ गहराई और 3D जुड़ा।

### फ़ोन पर जाँचिए
1. Chat, Family Room, Command Center खोलकर फ़ोन झुकाइए: पीछे की परतें और कार्ड हिलें।
2. 🎨 > किरदारों का रूप > रियल 3D: हर किरदार का नया मॉडल (Command Center की 🧊 पंक्ति में Filament चालू दिखे)।
3. धीमा फ़ोन/हीटिंग हो तो 🎨 में "कम हलचल" चालू करें।


## M22b — 3D depth UI (app 1.13.1 / code 29; relay unchanged at m21d)

**Kotlin यहाँ compile नहीं हुआ।** पहली जाँच GitHub Actions build, फिर फ़ोन।

- नया `Depth3D.kt`: फ़ोन झुकाने पर कार्ड असली perspective में घूमते हैं (`depth3D`), रंगीन उठान-परछाईं (`liftGlow`), और तीन परतों वाला parallax बैकग्राउंड + holo-floor grid (`DepthBackdrop`)।
- Dashboard: होलो-टावर, 9 टाइल और किरदारों की पट्टी में 3D tilt। हर किरदार के home page में प्रतीक (Emblem) सबसे ज़्यादा झुकता है, टाइल भी।
- बैटरी: accelerometer सिर्फ़ तब पढ़ता है जब ये स्क्रीन दिख रही हों और ऐप resumed हो। "कम हलचल" / effects बंद होने पर सेंसर नहीं चलता, एक स्थिर फ़्रेम दिखता है।
- नहीं बदला: Chat, Room, Command Center, Tower, Memory आदि का layout (अगला milestone)। असली फ़ोटो-जैसे 3D मॉडल के लिए `.glb` चाहिए (models/README देखिए)।

### फ़ोन पर जाँचिए
1. Dashboard खोलकर फ़ोन हल्का बाएँ-दाएँ/आगे-पीछे झुकाइए: टाइल और बैकग्राउंड अलग-अलग गहराई पर हिलें।
2. किसी किरदार का home खोलिए: प्रतीक सबसे ज़्यादा झुके।
3. 🎨 में "कम हलचल" चालू करें: सब स्थिर हो जाए।

## M22a — नया UI: 3D, होलोग्राम और Dashboard (app 1.13.0 / code 28; relay unchanged at m21d)

**Relay नहीं बदला।** सिर्फ़ APK नया है। Kotlin यहाँ compile नहीं हुआ (Android SDK नहीं): पहली जाँच GitHub Actions का build है, फिर फ़ोन।

### नया क्या है (App, NOT compiled or run here)
1. **Splash** (`Splash.kt`): arc-reactor लोगो, "STARK FAMILY M22", नारा, लोडिंग बार। ऐप खुलने पर एक बार (हर process में एक बार)।
2. **Main Dashboard** (`Dashboard.kt`) अब home है: कमांडर header, होलो-टावर (`HoloTowerHero`), सिस्टम स्थिति, 9 बड़े टाइल (AI चैट, फ़ैमिली रूम, कमांड सेंटर, स्किल्स, मेमोरी, सुरक्षा, कैमरा, ऑटोमेशन, और), 8 किरदारों की पट्टी, नीचे का बार। "और" में: Tower, थीम/रूप, गतिविधि, Brain Status, बबल, अनुमतियाँ, परिवार की सेटिंग, relay सेटिंग।
   - पहले Tower home था; अब Tower "और" और नीचे के 🗼 से खुलता है। 🎨 सेटिंग में "ऐप Tower से खुले" बंद हो तो ऐप सीधे चैट पर खुलता है (पहले जैसा)।
   - चैट में नया 🏠 बटन; चैट से Back दबाने पर Dashboard (बंद करने के लिए Dashboard से Back)।
3. **हर किरदार का अपना home page** (`CharacterHome.kt`, Dashboard की पट्टी से): holo-pad पर चमकता प्रतीक (`Emblems.kt`: Jarvis globe, Friday छल्ले+बार, Ultron लाल रत्न, Vision क्रिस्टल, Karen कमल, Dum-E हेलमेट, U अक्षर+छल्ला, Edith ढाल+ताला), भूमिका, स्थिति, 3-4 टाइल, उद्धरण, "बात करें"।
   - टाइल या तो असली स्क्रीन खोलते हैं (कमांड सेंटर, नियम, गतिविधि, सुरक्षा, अनुमतियाँ), या चैट-बॉक्स में एक शुरुआती वाक्य रखते हैं। **भेजना आपके हाथ में है; अपने-आप कुछ नहीं जाता।**
   - Friday और Dum-E पर असली संख्याएँ: बैटरी, स्टोरेज, ऐप की मेमोरी।
4. **रंग तस्वीरों के हिसाब से**: Ultron लाल, Dum-E सुनहरा, Vision जामुनी, Karen गुलाबी, Friday फ़िरोज़ी, U हरा, Edith चाँदी (Jarvis नीला वैसा ही)। थीम JSON और `Characters` दोनों बदले; पढ़ने लायक contrast के relay tests अब भी पास। आपने 🎨 में अपना JSON सेव किया हो तो वह पहले जैसा रहेगा।
5. **Command Center**: "STARK INDUSTRIES AI · OMNI-CORE" पैनल (बैटरी, ऐप की मेमोरी, relay का जवाब-समय, नेटवर्क, चल रहे काम), 8 किरदारों के रंगीन टैब, और Filament की स्थिति वाली पंक्ति।
6. **Filament GPU 3D** (`Filament3D.kt`): रियल 3D रूप में, मुख्य जगह पर, आपका `assets/models/<किरदार>.glb` GPU से (PBR रोशनी, texture, पारदर्शी पृष्ठभूमि, आवाज़ से हल्का फूलना)। `.glb` न हो, फ़ोन कमज़ोर हो, Filament शुरू न हो या फ़ाइल ख़राब हो, तो पुराना built-in 3D चलता है। अब `.glb` का 4000-त्रिभुज वाला नियम नहीं।
   - **Crash guard:** Filament शुरू करने से पहले एक झंडा लिखा जाता है, 10 फ़्रेम बनने पर मिटता है। ऐप native crash से मरे तो अगली बार Filament बंद रहता है और Command Center की 🧊 पंक्ति में "रुका" दिखता है; उस पर दबाइए तो फिर चालू।
   - APK में सिर्फ़ arm64-v8a और armeabi-v7a native libraries।

### जो इस बार नहीं है (ईमानदारी से)
- **मैंने कोई 3D मॉडल नहीं बनाया।** `.glb` आप लाएँगे (8 फ़ाइलें, `docs`/models README देखिए)। तब तक रियल 3D में built-in मॉडल दिखेगा, पहले जैसा।
- Filament के glTF में animation/skin अभी नहीं चलाए (मॉडल हल्का झूलता और बोलते समय फूलता है)।
- Tower, Family Room और बाक़ी पुरानी स्क्रीन का ढाँचा वही है; उन्हें नए रंग मिले हैं, नया layout नहीं।
- तस्वीरों वाली हर चीज़ (video call, invite, quick create, weather...) नहीं बनी, क्योंकि उनके पीछे अभी कोई असली फ़ंक्शन नहीं है। जो बटन दिखता है, वह कुछ असली करता है।
- Filament का version (1.51.5) और उसके API पर मैंने यहाँ build नहीं किया; build फ़ेल हो तो log भेजिए।

### फ़ोन पर जाँचिए
1. ऐप खोलिए: Splash, फिर Dashboard (पहली बार relay सेट न हो तो पहले जैसा सेटिंग dialog)।
2. 9 टाइल एक-एक करके दबाइए; "और" की सूची देखिए।
3. नीचे की पट्टी से Ultron, Karen, U, Edith आदि के home page खोलिए; एक टाइल दबाकर देखिए कि चैट-बॉक्स में वाक्य आता है, भेजा नहीं जाता।
4. Command Center: OMNI-CORE के आँकड़े और 🧊 पंक्ति।
5. `.glb` डालकर (नीचे) 🎨 > किरदारों का रूप > रियल 3D चुनिए; चैट में किरदार GPU से दिखे।
6. गड़बड़ हो तो भेजिए: Actions का build log, या 🧊 पंक्ति और Command Center का screenshot।

## M21d — Relay stays awake on Render, and the rest of the number/time phrases (app 1.12.3 / code 27; relay m21d)

**This release changes the relay too:** after the push, Render redeploys it by itself (see `docs/KEEPALIVE.md`).

### Relay (tested here: 324 tests pass, 13 of them new)
1. **Keep-awake pings** (`relay/keepalive.py`): once the relay is running it pings its own public `/health` every 60 seconds, so Render's 15-minute idle spin-down never happens and the first message after a quiet night is answered at once instead of after about a minute. Settings (all optional): `KEEPALIVE_SECONDS`, `KEEPALIVE_HOURS` (e.g. `7-23`), `KEEPALIVE_TZ_MINUTES`, `KEEPALIVE_URL`. Not started in tests or local runs.
2. The pings carry a `X-Keepalive` header and are left out of `/metrics`, so the request counts and latency numbers stay real.
3. `/security/status` now includes a `keepalive` block (on or off, interval, hours, pings sent/ok/failed, seconds since the last good one).
4. Relay version m20a to m21d.

### App (Kotlin NOT compiled or run here: needs the GitHub Actions build + a phone)
5. Security Center shows the keep-awake state: `🔔 relay जगा रखना: चालू, हर 60 सेकंड … आख़िरी सफल पिंग N सेकंड पहले`, in red after 3 failures in a row. An older relay shows "यह relay पुराना है".
6. **Number words now cover 1 to 99** in Hindi (all of इक्कीस to निन्यानवे, with common spellings) and English ("thirty seven minutes", "forty-five seconds").
7. **More time phrases:** "seven thirty", "six forty five pm", "half past seven", "quarter past six", "quarter to eight", "seven o'clock", "सात बजकर तीस मिनट", "सात बजने में दस मिनट" (= 6:50). An alarm time without am/pm or a time of day is still never guessed: it asks first.
8. Checked with the Java port (`tools/offline_check/`): 124 phrases, all behave as intended.

### Check on the phone
1. After deploying, Render Logs shows `STARTUP keepalive every 60s, hours=always`.
2. Security Center: the 🔔 line says "चालू", and "आख़िरी सफल पिंग" stays under about 70 seconds. Wait 20 minutes with the app closed, then send "नमस्ते": the answer should come in a few seconds, not a minute.
3. "सैंतालीस मिनट का टाइमर" = 47 minutes. "सात बजकर तीस मिनट पर अलार्म" asks to confirm 07:30. "alarm half past seven pm" sets 19:30 without asking.

### Limits (said honestly)
- **750 free hours per Render workspace:** one relay awake all month fits (about 744); a second free service awake all month does not, and Render then suspends all free services until the next month. In that case set `KEEPALIVE_HOURS=7-23`. Details and all settings: `docs/KEEPALIVE.md`.
- Render may restart a free service at any time; the pings resume by themselves, but one message right then can still wait a little.
- That a request from the service to its own public address counts as inbound traffic is how Render's edge normally works, but I could not test it against the real Render from here. The Security Center line and a 20-minute idle test show whether it works for you.
- Kotlin unverified, as before.

## M21c — The three limits M21b left open (app 1.12.2 / code 26; relay unchanged at m20a)

Same method as M21b: the parsing rules are checked with the Java port (`tools/offline_check/`, now 99 phrases, all behave as intended); relay tests unchanged and passing.

### Implemented, NOT compiled or run here (no Android SDK): needs the GitHub Actions build + a phone
1. **The long wait with Wi-Fi but no internet, or with a sleeping Render, is gone for phone-only commands.** Before sending, a message that is a timer/alarm/torch/DND/open-app command (or any message while Android calls the network "limited") first does ONE short check of the relay: `GET /health`, 5 seconds at most (`RelayClient.reachable`). If the relay answers, nothing changes: the message goes to the AI as always. If it does not, the command is done on the phone at once. (Before: up to ~40 s on a sleeping Render and up to ~2 minutes on Wi-Fi without internet, because each retry also waited out a 20 s connect timeout.) The check also nudges a sleeping Render to start waking.
2. **Messages that are not phone-only commands** ("मौसम कैसा है") on Wi-Fi without internet are now kept as 📮 unsent within 5 seconds instead of retrying for minutes. On a normal network with a sleeping Render they still wait for it to wake, which is the point of that wait (see limits).
3. **The floating bubble now has the same offline fallback** as the in-app chat. Both use one shared runner (`OfflineRun.kt`), so kill switch, confirm question, app-must-exist and no-guessing rules cannot drift apart. The bubble also keeps an unanswered message as unsent, clears it after a good answer, and shows the relay's own complaint (wrong token/URL) when a command worked offline.
4. **Number words are understood** right before a time unit or बजे/am/pm: "पाँच मिनट का टाइमर", "सुबह छह बजे का अलार्म", "five minute timer", "twenty five minutes", "a minute". Also डेढ़, ढाई, सवा, पौन, आधा/आधे, साढ़े N, पौने N for durations ("साढ़े तीन घंटे का टाइमर" = 3 h 30 min) and for clock times ("साढ़े पाँच बजे" = 5:30, "पौने आठ बजे" = 7:45). Words like "दो" and "एक" are turned into digits ONLY there, so "जगा दो", "खोल दो", "बंद कर दो" still mean what they always meant.
5. `Net.kt` now has three states (NONE / LIMITED / OK), used by 1 to 3.

### Check on the phone
1. Airplane mode, chat: "पाँच मिनट का टाइमर" → timer within a second or two.
2. Wi-Fi connected to a router with no internet: "5 मिनट का टाइमर" → done within about 5 seconds. "मौसम कैसा है" → under 📮 within about 5 seconds.
3. Stop the relay (or let Render sleep), mobile data on: "टॉर्च जलाओ" → torch on within about 5 seconds; then "आज का दिन कैसा रहेगा" still waits for Render to wake and gets an AI answer.
4. Relay healthy: "5 मिनट का टाइमर" still goes through the AI as before (maybe about half a second slower for the check).
5. Floating bubble, airplane mode: "टॉर्च जलाओ" works, and the confirm question for "कल 6 बजे का अलार्म" appears in the bubble.
6. "साढ़े पाँच बजे का अलार्म" asks to confirm 05:30; "सुबह साढ़े पाँच बजे जगा दो" does not ask. "डेढ़ घंटे का टाइमर" = 90 minutes.
7. "जगा दो", "टॉर्च बंद कर दो", "यूट्यूब खोल दो" still behave normally.

### Limits that remain (said honestly)
- A normal network with a sleeping Render: a message that is NOT a phone-only command still waits about 40 to 60 seconds, because the AI cannot answer until Render has woken up. That wait is correct, it cannot be removed.
- If a healthy relay takes more than 5 seconds to answer `/health`, a phone-only command runs on the phone instead of through the AI. That is harmless (the result is the same), only the AI's reply is skipped.
- Only the forms listed above are understood ("seven thirty" in words, "सैंतालीस" and similar are not). Anything not understood is never guessed: it is kept as unsent.
- The Kotlin itself is unverified; the Java port uses the JVM's regex engine, Android's is close but not identical.

## M21b — Fixes to the M21a offline fallback (app 1.12.1 / code 25; relay unchanged at m20a)

Found by reading M21a line by line (code, wiring, and what the relay client really does when the network is gone), then checking the parsing rules with a Java port of `OfflineIntent.kt` (`tools/offline_check/`, 59 phrases, all behave as intended). The relay's 311 tests still pass.

### Implemented, NOT compiled or run here (no Android SDK): needs the GitHub Actions build + a phone
1. **Airplane mode waited about 41 seconds before the offline command ran.** `RelayClient` retries 5 times with growing waits (so a sleeping Render can wake up), and only then throws; M21a only tried the offline commands after that. New `Net.kt`: if Android says there is no network at all, the message goes straight to the phone-only commands, no waiting. If it is not an offline command, it is kept as 📮 unsent at once.
2. **"टॉर्च मत जलाओ" turned the torch ON.** Any message with a negation (मत, नहीं, don't, never, not, no) is now never acted on.
3. **Questions were treated as commands** ("टॉर्च कैसे जलाते हैं?" turned it on). Messages with a question word or "?" are now never acted on.
4. **Two requests in one message: only the first was done, silently** ("टॉर्च जलाओ और 5 मिनट का टाइमर" set only the timer). Now nothing is done and the message is kept as unsent.
5. **"30 सैकंड" was counted as 30 hours** (the unit check did not know that spelling). Fixed; also accepted now: मिनिट, घण्टे/घण्टा, सेकण्ड.
6. **A full stop on the end broke "open app"** ("यूट्यूब खोलो।", "open youtube."). A trailing । . ! , ; : is now ignored.
7. **Nukta typed two ways** (ड़ as one character or as ड + ़) now means the same thing: text and patterns are Unicode-normalised the same way. Same for the app-name aliases.
8. **Word boundaries:** the old `\b` treats Devanagari differently on a JVM and on Android, so "मत" would have been found on one and missed on the other. Replaced by explicit lookarounds that mean the same everywhere.
9. **"am"/"pm" matched the start of a word** ("6 amazing"), and a 3-digit number could be read as an hour ("1234"). Fixed.
10. **Open-app guessing.** "ok चलाओ" could open Facebook (a loose "contains" match). Now: at most 3 words; filler words (ऐप, मेरा, का…) dropped; "इसे/यह/कुछ" refused; the app must really exist on the phone, else the message is kept as unsent; a loose match asks first, with the real app name. "चालू करो" no longer means "open" (it means turn on).
11. **"on" and "off" together, or neither, is not acted on** (torch, do-not-disturb).
12. **Kill switch on:** it now says "⛔ kill switch चालू है: कोई क्रिया नहीं हुई" (before, silence).
13. **A wrong token or URL was hidden** when an offline command happened to work. The relay's complaint is now shown too ("ℹ relay: …").
14. **Haptic:** a command that worked offline gives the "ok" feedback, not the "error" one.

### Known limits (not fixed, said honestly)
- **Wi-Fi connected but no internet, or Render asleep/down:** Android still reports a network, so the ~41 s wait stays before the offline commands run. That wait is what lets a sleeping free-tier Render wake up, so it cannot simply be cut. Only "no network at all" is instant.
- **The floating bubble** (`OverlayService`) has no offline fallback; only the in-app chat and in-app voice (everything through `ChatViewModel.send`) do.
- Number **words** ("पाँच मिनट") are not understood, only digits (Hindi digits too). Speech-to-text normally gives digits.
- The Kotlin itself is unverified. The Java port uses the JVM's regex engine, Android's is close but not identical, so the phone test below still matters.

### Check on the phone
1. Airplane mode, chat: "5 मिनट का टाइमर" → "📴 इंटरनेट बंद है…" and the clock gets a 5-minute timer within a second or two.
2. Airplane mode: "मौसम कैसा है" → at once "✗ इंटरनेट बंद है…" and it appears under 📮 अधूरा संदेश.
3. "टॉर्च मत जलाओ" and "टॉर्च जलाओ और 5 मिनट का टाइमर": nothing runs, both kept as unsent.
4. "30 सैकंड का टाइमर": 30 seconds (not 30 hours). "टॉर्च जलाओ।" and "यूट्यूब खोलो।" work.
5. "कल 6 बजे का अलार्म": asks to confirm 06:00. "सुबह 6 बजे का अलार्म": no question.
6. "गाना चलाओ": no app opens, kept as unsent.
7. ⛔ kill switch on, then "टॉर्च जलाओ" offline: the kill-switch line, nothing happens.
8. Wi-Fi on but relay stopped on Render: after about 40 s the command still works (the known wait).

## M21a — Offline fallback, no AI needed (app 1.12.0 / code 24; relay unchanged at m20a)

### Implemented, NOT compiled or run here (no Android SDK): needs the GitHub Actions build + a phone
- **`OfflineIntent.kt`:** if the relay cannot be reached (no internet, Render asleep or down, or the model stays busy), a few plain device commands still work **on the phone itself, with no AI**: timer, alarm, torch on/off, do-not-disturb on/off, open an app. Hindi, Devanagari digits, Hinglish and English phrasing ("5 मिनट का टाइमर", "सुबह 6:30 का अलार्म", "10 मिनट बाद जगा दो" → a timer, "टॉर्च बंद करो", "यूट्यूब खोलो").
- Same safety as always: the existing confirm dialog and kill switch apply; an alarm hour that could be morning or evening ("कल 6 बजे") is **never guessed**, it asks first; unrecognised or unclear text is **not** acted on and is kept as 📮 unsent. Chat shows "📴 Relay नहीं मिला, पर यह सीधे फ़ोन पर हो सकता है (बिना AI)".
- The parsing rules were checked with a Python port on 30 phrases (29 behaved as intended; the one miss was a mistyped test phrase, not a rule bug). The Kotlin itself is unverified.

### NOT in M21a
- **Still no on-device language model.** Offline = these few commands only; free-form chat still needs the relay. See the note below on how to decide.
- Only the failure path uses it: when the relay works, everything goes through the AI as before.

### On-device model: what is known (checked in Google's docs, Dec 2026)
- MediaPipe's LLM Inference API is "maintenance-only"; Google points new work to **LiteRT-LM** (Kotlin API, listed stable). Gemma 3 1B (int4) is about 0.5 GB and Google suggests at least 4 GB RAM; its published phone numbers are for flagship phones (Galaxy S24 Ultra class), **none for a Snapdragon 695**, so speed and Hindi quality on a vivo T2 5G must be tested, not assumed.
- Cheapest test before any code: install Google's "AI Edge Gallery" app, download Gemma 3 1B, ask it 5 Hindi questions and some timer/alarm requests. If the speed and Hindi are acceptable, integration (LiteRT-LM, off by default, "📱 फ़ोन पर चला" label, cloud never used silently) is worth building; if not, this M21a fallback is the right ceiling for this phone.

### Check on the phone
1. Turn on airplane mode, then in chat type "5 मिनट का टाइमर": a "📴" note, then the clock app gets a 5-minute timer.
2. "कल 6 बजे का अलार्म": the phone asks to confirm 06:00 (it does not guess). "सुबह 6 बजे का अलार्म": no question.
3. "टॉर्च जलाओ" / "टॉर्च बंद करो"; "यूट्यूब खोलो".
4. "मौसम कैसा है": nothing is run; the message appears under 📮 अधूरा संदेश in 🎛 कमांड.
5. ⛔ kill switch on, then "टॉर्च जलाओ" offline: nothing happens.

## M20a — Ultimate Evolution, first slice (app 1.11.0 / code 23, relay m20a)

### Implemented AND tested here (relay: 311 unit tests pass, 52 of them for M17–M20)
- **Token rotation without downtime:** set `APP_TOKEN_NEXT` on Render (add it by hand under Environment; it is deliberately not in render.yaml so a blueprint sync cannot prompt or break). The relay then accepts both. `GET /security/status` says which token the app used and what to do next, and never shows a secret. Comparison is constant-time for both tokens. "Revoke access" = change `APP_TOKEN` (there are no per-device sessions in this design).
- **Metrics without content:** `GET /metrics` (token) gives uptime, request counts, 5xx and 401 counts, p50/p95 latency (overall and per route), the last 15 minutes, next-token uses, provider health. Only route, status code and duration are recorded: no headers, bodies, tokens or text.

### Implemented, NOT compiled or run here (no Android SDK): needs the GitHub Actions build + a phone
- **🛡 Security Center** (`SecurityCenter.kt`, chip "🛡 सुरक्षा" in 🎛 कमांड): permission dashboard (mic, camera, location incl. "always", notifications, accessibility, overlay, notification access, contacts, calendar, SMS, all-files) with what each is for, ✓/✗ and a button to the right Android settings page; **⛔ Emergency Stop** (kill switch + plans + voice + camera wait); token/rotation status and unauthorized-attempt count; diagnostics (app/relay version match, uptime, requests, 5xx, latency, last 15 min); the relay's recent tool decisions (time, tool, status only); shortcut to the encrypted memory backup.
- **Crash log** (`CrashLog.kt`): a crash writes time, error type, a short message and the first stack lines to a file on the phone, shown in the Security Center. Never sent anywhere.
- **Unsent-message keeper:** when a message gets no answer (relay down, model busy), it is saved and shown in 🎛 कमांड as "📮 अधूरा संदेश" with 🔁 फिर भेजो. Cleared by the next good answer.
- **Mode indicator:** the strip says "☁ क्लाउड (आपका relay)" or "📴 ऑफ़लाइन: जवाब नहीं आएँगे, संदेश सुरक्षित".
- **Voice:** 🔁 दोहराओ (replays the last spoken reply) and ⏹ now also stops speech. Already in M16 and unchanged: interrupt, voice picker per character, speed, device/cloud voice, text chat as fallback, visible 🎤 state, wake word only if you turn it on.
- **Release signing path:** `build.gradle.kts` signs `release` only if CI provides the key variables; new workflow `release-apk.yml` (manual or `v*` tag) decodes the key from GitHub secrets into a temp file, builds, **verifies the certificate is not the debug one**, and deletes the key. Debug builds are untouched. Read `docs/RELEASE.md` first: installing a release APK over the debug install means uninstalling it, which erases app data.

### NOT in M20a (honest list)
- **No on-device (local) AI model.** Adding one needs a new native dependency (e.g. MediaPipe LLM or llama.cpp) plus a model download of roughly 1–3 GB, and only works well on phones with plenty of RAM. I cannot add or verify that here; without it, "offline" means "no answers, nothing lost". If you want it, say so and give the phone's RAM.
- No server-side job queue (nothing in the app needs the cloud to run work later).
- Relay metrics and the audit log reset when Render restarts the relay; there is no persistent monitoring or alerting.
- No automatic secret scanning or dependency review; no R8/minification; no Play Store signing.
- Rules still cannot hear "charger plugged" instantly (15-minute check, from M19).

### Check on the phone
1. 🎛 कमांड > 🛡 सुरक्षा opens. Permission rows show ✓/✗; tap "खोलो" on a ✗ and return, then 🔄.
2. Diagnostics: app 1.11.0, relay m20a, "मेल ✓", uptime/requests/latency filled in.
3. Turn Wi-Fi/data off, send a chat message: error note says the message is safe; 🎛 shows 📮 with the text; turn network on, 🔁 फिर भेजो sends it.
4. Speak/read a reply, then 🎛 > 🔁 दोहराओ plays it again; ⏹ stops it.
5. ⛔ अभी सब रोको: strip shows kill switch on; ▶ फिर चालू करो restores.
6. Token rotation dry run (optional): add APP_TOKEN_NEXT=<new> on Render, put the new token in the app, 🔄 in Security Center: "ऐप नए token पर है…". Then set APP_TOKEN to the new value and remove APP_TOKEN_NEXT.

## M19a — Autonomous Evolution (app 1.10.0 / code 22, relay m19a)

### Implemented AND tested here (relay: 298 unit tests pass, 39 of them for M17–M19)
- Rule triggers `charging_start`, `charging_stop`, `network_change` (to wifi/mobile/none): validated on the relay, taught by voice/text like any rule, prompt tells the model to say the check delay honestly.
- Orchestrator idempotency: the same `run_id` never runs twice (finished = saved answer replayed, running = refused).

### Implemented, NOT compiled or run here (no Android SDK): needs the GitHub Actions build + a phone
- The three new triggers on the phone. Android has no always-on, battery-cheap way to hear "charger plugged" or "Wi-Fi joined" for a background app, so the existing 15-minute WorkManager job compares with last time: **a rule can fire up to ~15 minutes late**, and the rule text says so. Nothing runs in the background all the time.
- Per-rule **pause** (1 hour / 1 day, automatic resume; logged as "skipped: paused"), kept separate from ⏻ disable.
- Per-rule **🧪 परखो**: shows whether conditions hold right now and what level would happen, running and logging nothing.
- Every rule card now shows its **risk** (from its actions, in code), the **permissions it needs**, and its **last result**.
- **Background health line** in 🧭 > setup: when the 15-minute check last ran, with a warning if it is older than 45 minutes (battery saver / vendor restrictions), plus a plain note that Android gives no guarantee.
- Already in M16 and unchanged: rules start at L1 (suggest only), calls/messages can never be automatic, kill switch, "why did this run" log, edit by re-teaching, delete, battery-optimization and permission shortcuts, Doze-friendly design (WorkManager + inexact alarms, no foreground service).

### Not done in M19a (honest list)
- No foreground service was added: nothing in M19 needs a user-visible ongoing task, so adding one would only cost battery.
- The relay has no job queue (nothing genuinely needs the cloud to run later); only the idempotency and the existing retry/budget ceilings.
- No "selected app state" trigger beyond the existing "app opened"; no calendar trigger.
- Pause timestamps live in app preferences, not in the rule database, on purpose (no new database migration on top of M17's).
- Smart-home integrations: none (no supported API was in scope; the existing Wi-Fi/Bluetooth actions only open the system panel).

### Check on the phone
1. 🧭 > नियम: teach "जब मैं चार्जर लगाऊँ तो DND बंद कर दो" → draft says "जाँच हर ~15 मिनट में". Save.
2. Card shows जोखिम / ज़रूरी अनुमतियाँ (DND अनुमति) / (no "आख़िरी" yet).
3. 🧪 परखो → a sentence, and "❓ क्यों चला" still shows nothing new.
4. ⏸ 1 घंटा → red "पॉज़ है … तक"; ▶ पॉज़ हटाओ clears it.
5. Plug the charger, wait up to ~15–20 min (or open the app so the worker runs): the log shows `ran`/`skipped` with the reason.
6. Setup panel: "बैकग्राउंड जाँच … मिनट पहले चली ✓".

## M18a — Visual Evolution (app 1.9.0 / code 21; relay unchanged at m17a)

### Implemented, NOT compiled or run here (no Android SDK in this environment): needs the GitHub Actions build + a phone
- **🎛 Command Center** (`CommandCenter.kt`, button "🎛 कमांड" on the chat header). Plain 2D Compose; the M15 holograms/3D keep their own low-power fallback and are not touched.
  - Always-visible status strip: 🎤 listening, 📷 camera open / picture being sent, relay up (version + ms), kill switch.
  - Centre ring with the character's state (ready / listening / looking / thinking / stopped); static when "गति कम" is on.
  - Panels, each opens something real: agents (tap = talk to that one), 📚 याददाश्त (opens Memory; shows conflict count), 📋 गतिविधि (opens Activity), 🩺 सिस्टम (battery, network, relay time + version match; tap = full Brain Status), ⚙ running tasks, ✋ approvals waiting.
  - Bottom bar, always reachable: 🎤 push-to-talk (fills the task box), ⏹ Stop (stops plans on the relay + stops waiting for the camera), ▶ resume, 🔇/🔊 mute this character, 🆕 clear this chat, ⛔ kill switch.
- **Orchestrator on the phone** (`Orchestra.kt` + `RelayClient`): give Jarvis a big goal; the relay plans (≤5 steps, ≤8 calls, ≤50 s) and the screen shows every step, who did it and the combined answer. Steps that would send/delete/share/buy/call are never run: they show as ✋ and "✅ चैट में करवाओ" hands them to the normal chat, where the phone's own "करूँ?" dialog and kill switch still apply. Per-plan ⏹ and a global Emergency Stop (new plans refused until ▶).
- **Camera consent and visibility** (`Camera.kt`, `MoreTools.kt`): the confirm dialog now says exactly where the picture goes (your relay → cloud vision model, not read on the phone) and that it is deleted afterwards; "camera open" / "sending" indicator; Stop drops the picture before anything is sent; the answer shows the model's confidence and a warning under 60%, plus which model read it.
- Relay ping falls back to `/health` for relays older than m17a.

### Not done in M18a (honest list)
- No 3D avatar inside the dashboard (the ring is 2D on purpose; M15 3D stays in chat/room).
- Stop cannot close the system camera app once it is open; it makes the app stop waiting and discard the picture.
- The relay's `/orchestrate/plan` preview is not used by the phone yet (plans run directly).
- Run history lives in memory only: closing the app clears the task list.
- No automated Android tests; nothing here has been compiled.

### Check on the phone
1. Chat header → 🎛 कमांड: status strip, ring, panels appear; 🔄 refreshes relay/battery/network.
2. Tap 📚 / 📋 / 🩺 panels and the agent chips: each opens its screen or switches character.
3. Type a goal ("मौसम देखो और छाता ले जाने की सलाह दो") → ▶ चलाओ: steps fill in with names and a final answer.
4. Goal with a send step ("Mummy को संदेश भेजो कि मैं देर से आऊँगा"): a ✋ line appears and nothing is sent; "✅ चैट में करवाओ" opens chat and the phone asks first.
5. ⏹ during a plan, then ▶; ⛔ then check that ▶ चलाओ refuses.
6. 📷 देखो: consent text names the relay and cloud model; the strip shows 📷; ⏹ before taking the picture → nothing is sent.

## M17a — Intelligence Evolution (app 1.8.0 / code 20, relay m17a, API v1)

### Implemented AND tested here (relay: 292 unit tests pass, 33 of them new)
- Relay version fixed: `VERSION` was still `m13a`; now `m17a`, single source in `relay/contract.py`; the old test that hard-coded `m13a` now reads the constant.
- App↔relay contract: `/version`, compat verdict, headers, API doc (`docs/API_CONTRACT.md`).
- Tool policy: level / approval / timeout / per-minute rate limit for all 40 tools, audit log without argument content, `/tools/registry`, `/audit`.
- Orchestrator: planner (model, with talent-registry fallback), bounded runner, loop detection, approval holds, cancel, global Stop/Resume, budget limits.
- Summarizer returns `explicit` + `confidence` per fact.

### Implemented, NOT compiled or run here (no Android SDK in this environment): needs the GitHub Actions build + a phone
- Memory 2.0 on the phone (`Memory.kt`, `MemoryScreen.kt`): Room v1→v2 migration (new columns `origin`, `confidence`, `project`, `conflictWith`); stated vs inferred; repeats never downgrade; narrow contradiction check (flipped "not" or changed number) → both facts flagged and kept out of the AI's context until you press "✅ यह वाली सही है"; inferred facts reach the AI labelled as guesses; `#tag` at the start of a new note groups it into a project (search by tag works); backup/restore carries the new fields (old backups still restore; conflict flags are not carried over).
- App sends version headers (`RelayClient.kt`, `BuildConfig`); 🧠 Brain Status shows relay version and any mismatch.
- `contradicts()` logic was checked with a Python port on 9 sentence pairs (all behave as intended after one fix); the Kotlin itself is unverified.

### Already in M16 (not rebuilt): hybrid keyword+embedding retrieval, memory view/edit/delete/export, AES-GCM encrypted backup, model router with key pools/cooldown/circuit breaker/fallback tiers (text, vision, speech), kill switch.

### Pending (by design, later milestones)
- Phone UI for the orchestrator (Active Tasks panel, approvals, Stop button) → M18 Command Center. The endpoints exist and are tested; nothing in the app calls them yet.
- Vector search over *episodes/notes* with source-quality ranking beyond what M16 has.
- M18 (Command Center, camera consent flow), M19 (automation hardening), M20 (hybrid local AI, security center, release signing).

### Known limitations
- Contradiction detection is deliberately narrow; "my name is A" vs "my name is B" is not caught.
- Orchestrator runs are synchronous (≤50 s); on Render free tier a cold start can eat part of that.
- Rate limiter and audit log live in relay memory: they reset when Render restarts the relay.
- Debug keystore is still committed on purpose (installable CI builds). Release signing is M20.

### Do before installing 1.8.0
1. In 📚 याददाश्त make an encrypted backup (migration is written to keep data, but this is a DB schema change that was not run on a phone).
2. Push, wait for the green Actions build, install over the old app.
3. Check: Memory opens and old facts are there; 🧠 Brain Status shows `RELAY m17a · API v1 · app 1.8.0`.
