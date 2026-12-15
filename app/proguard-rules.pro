# SQLCipher uses JNI callbacks into these classes.
-keep class net.zetetic.database.** { *; }
# Tink and BouncyCastle are looked up reflectively in places.
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.crypto.tink.**
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**
# PDFBox optional JPX/JBIG2 decoders are not bundled.
-dontwarn com.gemalto.jp2.**
-dontwarn com.tom_roush.pdfbox.**
-keep class com.tom_roush.pdfbox.** { *; }
-dontwarn javax.annotation.**
-dontwarn com.google.errorprone.annotations.**
