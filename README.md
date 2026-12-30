# Buffy Call

أبلكيشن صغير كيربط مع ntfy topic `fanash-buffy-93k7`. ملي توصلك رسالة بصوت عالي (priority 4 ولا tag bell) كيعيط، كيهز، وكيقرا الرسالة بالصوت.

## البناء ف Termux

```bash
pkg install openjdk-25 git
# java 25 gradle.properties (نفس VIKING)
echo 'org.gradle.java.home='$PREFIX'/lib/jvm/java-25-openjdk' >> ~/.gradle/gradle.properties
git clone https://github.com/safouanboukitab0-bit/buffy-call.git
cd buffy-call
echo 'sdk.dir='$HOME'/android-sdk' > local.properties   # بدلو بمسار SDK ديالك
gradle assembleDebug
termux-open app/build/outputs/apk/debug/app-debug.apk
```

## الاستعمال

1. حل الأبلكيشن، عطي إذن الإشعارات.
2. ور بالـ "شعل المراقبة".
3. صيفط رسالة ل ntfy topic كي Priority 4، التيليفون كيعيط.
