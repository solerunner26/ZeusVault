# SQLCipher uses JNI callbacks into these classes.
-keep class net.zetetic.database.** { *; }
# Tink and BouncyCastle are looked up reflectively in places.
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.crypto.tink.**
# PDFBox uses CMS and the vault uses Argon2. Neither uses EST certificate enrolment.
# Fail minified builds if EST (including its permissive trust manager) becomes reachable.
-keep class !org.bouncycastle.est.**,org.bouncycastle.** { *; }
-checkdiscard class org.bouncycastle.est.**
-dontwarn org.bouncycastle.**
# PDFBox optional JPX/JBIG2 decoders are not bundled.
-dontwarn com.gemalto.jp2.**
-dontwarn com.tom_roush.pdfbox.**
-keep class com.tom_roush.pdfbox.** { *; }
-dontwarn javax.annotation.**
-dontwarn com.google.errorprone.annotations.**
# ML Kit text recognition (bundled model) wires its components through reflection; R8 full mode
# otherwise strips fields it reads at runtime and OCR crashes in release builds.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_text_common.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_common.** { *; }
-keep class com.google.android.gms.internal.mlkit_common.** { *; }
-keep class com.google.firebase.components.** { *; }
-dontwarn com.google.android.gms.internal.mlkit_**
# Strip verbose, debug, and info logs in release builds.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
