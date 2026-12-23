MannatHub Update Patch
======================

इस patch में शामिल बदलाव:
1) Main App version 1.8 (code 8) -> 1.9 (code 9)
2) Engineer App version 6.0 (code 6) -> 6.1 (code 7)
3) दोनों ऐप में All Devices का counting number अब खाली किए गए पुराने slot को दोबारा इस्तेमाल नहीं करता। नया device हमेशा अगला नया number लेता है।
4) Delete/Remove के बाद खाली slot सुरक्षित रहता है। Import/Restore में मौजूद खाली slots भी सुरक्षित रखे जाते हैं।

कॉपी करने का तरीका:
- ZIP खोलें।
- अंदर app/ और engineer/ तथा version.json फाइलें उसी नाम के project root में merge/copy करें।
- किसी दूसरी फाइल को delete न करें।

Build command (project root से):
./gradlew :app:assembleDebug :engineer:assembleDebug

महत्वपूर्ण सीमा:
यह patch केवल counting-number reservation और version increment लागू करता है। Red Data का Matching बटन, Barcode Matched की अलग history screen, UC – Uninstallation Completed का pink status और scanner/flashlight का continuous preview व्यवहार इस patch में अभी implement नहीं है। इन्हें पूरा बताकर build-ready कहना गलत होगा।
