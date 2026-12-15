Rahmot Caller - Android Studio project

Rahmot Caller অ্যাপটি amarip.net-কে Android WebView-তে খোলে এবং Android-এর Native AudioManager দিয়ে Earpiece/Speaker route ও Voice-call volume নিয়ন্ত্রণের চেষ্টা করে।

গুরুত্বপূর্ণ সীমাবদ্ধতা:
- এটি এখনো পরীক্ষামূলক starter app; amarip.net-এর নিজস্ব SIP/WebRTC source code নেই।
- WebView-এর WebRTC অডিও যদি Android communication audio route ব্যবহার না করে, তাহলে Earpiece বা Voice-call volume slider কাজ নাও করতে পারে। সে ক্ষেত্রে amarip-এর কলিং ইঞ্জিন/সোর্স বা তাদের ডেভেলপারের সহযোগিতা প্রয়োজন হবে।
- Proximity অংশটি স্ক্রিন কালো/অত্যন্ত dim করে; Android-এর privileged screen power control নয়।
- কোনো SIP username/password এই প্রজেক্টে রাখা হয়নি। ব্যবহারকারী নিজে amarip.net-এ লগইন করবেন।

Build:
1. Android Studio-তে এই ফোল্ডার Open করুন।
2. Gradle sync সম্পন্ন করুন (Android Gradle Plugin 8.7.3, Gradle 8.9+, JDK 17, Android SDK 35)।
3. ফোনে USB debugging চালু করে Run করুন, অথবা Build > Build APK(s) ব্যবহার করুন।
4. প্রথমবার Microphone permission Allow করুন।
5. amarip-এ লগইন করে কল শুরু করুন; তারপর অ্যাপের নিচে “কল অডিও চালু” চাপুন, এরপর Earpiece/Speaker পরীক্ষা করুন।

এই সোর্স এখনো ফোনে বাস্তবে পরীক্ষা করা হয়নি; কাজ করবে বলে নিশ্চয়তা নয়।
