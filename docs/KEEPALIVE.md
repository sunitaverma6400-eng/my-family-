# Relay को Render पर जगा रखना (keep-awake)

## क्या होता है
Render का free web service **15 मिनट बिना किसी request के** सो जाता है; अगला संदेश उसे जगाने में क़रीब **1 मिनट** लेता है। M21d से relay हर **60 सेकंड** अपने ही public `/health` को ping करता है। वह request Render के रास्ते से आती है, इसलिए "traffic" गिनी जाती है, और relay सोता नहीं। इसके बाद पहले संदेश का जवाब भी तुरंत आता है।

- कुछ करना नहीं पड़ता: Render `RENDER_EXTERNAL_URL` अपने-आप देता है। Deploy के बाद Render **Logs** में यह लाइन दिखनी चाहिए: `STARTUP keepalive every 60s, hours=always`
- ऐप में: 🛡 Security Center > "🔑 पहुँच और token" में लिखा दिखेगा: `🔔 relay जगा रखना: चालू, हर 60 सेकंड … आख़िरी सफल पिंग N सेकंड पहले`
- ping में कोई token या secret नहीं जाता; किसी AI provider से बात नहीं होती; ये `/metrics` की गिनती में भी नहीं आते।

## सबसे ज़रूरी चेतावनी: 750 घंटे
Render हर **workspace** को महीने में सिर्फ़ **750 free instance hours** देता है, सारे free web services मिलाकर। एक relay पूरे महीने जागा रहे तो ~744 घंटे लगते हैं, यानी लगभग पूरा हिस्सा। **अगर उसी workspace में कोई और free web service भी जागी रहती है (जैसे दूसरा relay), तो घंटे महीने के बीच में ख़त्म हो जाते हैं और Render सारे free services महीने के अंत तक बंद कर देता है।**

इसलिए उसी workspace में दूसरा free service हो तो ये करें: Render > stark-family-relay > Environment में डालिए
- `KEEPALIVE_HOURS` = `7-23` (सिर्फ़ सुबह 7 से रात 11 बजे तक जगाए रखो; ~16 घंटे/दिन, यानी ~500 घंटे/महीना)

## सेटिंग (सब वैकल्पिक, Render > Environment)
| नाम | मतलब | डिफ़ॉल्ट |
|---|---|---|
| `KEEPALIVE_SECONDS` | कितने सेकंड बाद ping। `0` या `off` = बंद। 30 से 840 के बीच रखा जाता है | `60` |
| `KEEPALIVE_HOURS` | सिर्फ़ इन स्थानीय घंटों में ping, जैसे `7-23` या रात के पार `22-6` | हमेशा |
| `KEEPALIVE_TZ_MINUTES` | `KEEPALIVE_HOURS` का समय-क्षेत्र, UTC से कितने मिनट आगे | `330` (भारत) |
| `KEEPALIVE_URL` | किस पते को ping करना है | `RENDER_EXTERNAL_URL` |

## जो इससे नहीं होगा (साफ़ बात)
- Render लिखता है कि वह free service को **किसी भी समय restart** कर सकता है। Restart के बाद ping अपने-आप फिर शुरू हो जाते हैं, पर उस पल एक संदेश थोड़ा रुक सकता है।
- घंटे ख़त्म हो गए तो service बंद हो जाती है, और ping भी बंद; ऐप तब भी बिना AI वाले आदेश (टाइमर, टॉर्च आदि) फ़ोन पर चला लेता है।
- Render कहता है कि free service का "असामान्य रूप से ज़्यादा" बाहर जाने वाला traffic उसे suspend करा सकता है। यहाँ रोज़ 1,440 बहुत छोटी requests हैं (महीने में कुछ MB), जो इससे बहुत नीचे हैं।
- दूसरी परत (वैकल्पिक): किसी free ping सेवा (जैसे cron-job.org) से `https://<आपका-relay>.onrender.com/health` को हर 1 से 5 मिनट पर बुलवाइए। तब relay बीच में कभी सो भी जाए तो वह जगा देगी। ऐप-वाली जाँच (`/health`, 5 सेकंड) इसके बिना भी चलती रहती है।
