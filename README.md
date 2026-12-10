# Mannat Hub (मुख्य ऐप) + Mannat Engineer (इंजीनियर ऐप)

एक ही GitHub रेपो (`MannatHub`) में दोनों ऐप हैं। दोनों अलग-अलग बनती हैं।

## फ़ोल्डर कैसे लगे हैं
```
MannatHub/                      <- रेपो का मुख्य फ़ोल्डर (MannatHub.zip)
  app/                          <- मुख्य ऐप: src/main/java, res, AndroidManifest.xml, google-services.json
  engineer/                     <- इंजीनियर ऐप (engineer.zip को इसी के अंदर खोलिए)
  firebase/FIREBASE_RULES.txt   <- Firestore Rules
  version.json                  <- मुख्य ऐप की वर्शन जानकारी (अपडेट इसी से पता चलता है)
  engineer/version.json         <- इंजीनियर ऐप की वर्शन जानकारी
  .github/workflows/release.yml <- अपने-आप Release बनाने वाला
  settings.gradle.kts, build.gradle.kts, gradle.properties, gradlew, gradle/wrapper/
  build_hub.sh, build_engineer.sh
```

## ज़िप खोलना
```
cd ~
unzip MannatHub_new.zip                    # -> ~/MannatHub
unzip engineer_new.zip -d ~/MannatHub      # -> ~/MannatHub/engineer
```

## APK बनाना (अलग-अलग कमांड)
```
cd ~/MannatHub
bash build_hub.sh         # मुख्य ऐप  -> MannatHub.apk
bash build_engineer.sh    # इंजीनियर ऐप -> MannatEngineer.apk
```
इंस्टॉल हमेशा उसी APK से कीजिए जो इन स्क्रिप्ट से बनी है (app-debug / engineer-debug)।

## ऐप के ऊपर ऐप इंस्टॉल (अपडेट) क्यों कभी-कभी फ़ेल होता है
Android तभी पुरानी ऐप के ऊपर नई चढ़ाने देता है जब तीनों बातें मिलें: पैकेज नाम वही, `versionCode` बड़ा, और **signing key वही**।
"package conflicts" / "package invalid" का मतलब लगभग हमेशा यही है कि नई APK दूसरी key से बनी है या फ़ाइल अधूरी उतरी है।
इसलिए हर बिल्ड (WSL में भी और GitHub में भी) एक ही `~/.android/debug.keystore` से होना चाहिए। उस फ़ाइल को सँभालकर रखिए।

## signing key (अनइंस्टॉल से बचने के लिए)
ऐप के ऊपर ऐप तभी चढ़ती है जब हर बार **वही key** हो। डिफ़ॉल्ट में सारे बिल्ड `~/.android/debug.keystore` से sign होते हैं (पहले जैसा ही), इसलिए **कुछ नया करने की ज़रूरत नहीं**,
बस उस फ़ाइल का बैकअप रखिए। जाँच (दोनों की SHA256 एक हो):
```
keytool -list -v -keystore ~/.android/debug.keystore -storepass android | grep SHA256
keytool -printcert -jarfile ~/MannatHub/app/build/outputs/apk/debug/app-debug.apk | grep SHA256
```
(वैकल्पिक) चाहें तो अपनी अलग key `~/.android/mannat_release.jks` (alias `mannat`, password `mannat123`) रख सकते हैं; वह मिलने पर बिल्ड उसी से sign होगा।
GitHub पर वही key चाहिए: `base64 -w0 ~/.android/debug.keystore` का टेक्स्ट Secret **DEBUG_KEYSTORE_B64** में।

## GitHub पर अपने-आप Release (एक बार का सेटअप)
1. रेपो `tarsemji2024-alt/MannatHub` **public** रहे। `main` पर push कीजिए।
2. WSL में चलाइए और जो लंबा टेक्स्ट आए, कॉपी कीजिए:
   ```
   base64 -w0 ~/.android/debug.keystore
   ```
   GitHub रेपो -> Settings -> Secrets and variables -> Actions -> **New repository secret**:
   नाम `DEBUG_KEYSTORE_B64`, वैल्यू वही टेक्स्ट। (यही key होगी तो ऐप के ऊपर ऐप चढ़ेगी।)
3. आगे से: बदलाव करके `app/build.gradle.kts` (और/या `engineer/build.gradle.kts`) में `versionCode` +1 और `versionName` बढ़ाइए,
   और `version.json` (और `engineer/version.json`) में भी **वही नंबर** लिखिए, फिर push।
   कुछ मिनट में Release बन जाएगी (MannatHub.apk + MannatEngineer.apk + version फ़ाइलें) और फ़ोन की ऐप अपडेट माँगेगी।
   नंबर मेल न खाएँ तो GitHub में बिल्ड रुककर साफ़ कारण दिखा देगा।

## फ़ोन में अपडेट कैसे चलता है
- ऐप खुलते ही नई वर्शन देखती है। Profile में "Check for Update" से हाथ से भी देख सकते हैं।
- नई वर्शन मिलने पर: संदेश -> डाउनलोड (फ़ोन में सेव) -> पहली बार "इस स्रोत से इंस्टॉल की अनुमति" -> **Install Now**।
- डाउनलोड की हुई APK फ़ोन में रहती है; वही वर्शन दोबारा डाउनलोड नहीं होती। Profile -> Update में सेव की हुई फ़ाइलें देख, Install या Delete कर सकते हैं।
- इंस्टॉल से पहले ऐप ख़ुद जाँचती है (वही पैकेज, नई वर्शन, वही key) और ग़लती हो तो साफ़ कारण बताती है।
- इंजीनियर ऐप में `engineer/version.json` में `"forceUpdate": true` हो तो अपडेट होने तक ऐप लॉक रहती है।

## Firebase Rules
`firebase/FIREBASE_RULES.txt` को Firestore -> Rules में चिपकाकर Publish कीजिए (ADMIN_EMAIL की जगह अपना ईमेल)।
