# Keep Tesseract4Android and Leptonica JNI classes/methods
-keep class com.googlecode.tesseract.** { *; }
-keep class com.googlecode.leptonica.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# Keep PdfBox-Android & BouncyCastle provider classes used for encrypted PDFs
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-keep class org.bouncycastle.jce.provider.** { *; }
-keep class org.bouncycastle.jcajce.provider.** { *; }
-keep class org.bouncycastle.crypto.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn com.tom_roush.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**

# Keep Kotlinx Serialization route and PDF model classes
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class com.example.ui.navigation.** {
    kotlinx.serialization.KSerializer Companion;
}
-keepclassmembers class com.example.data.pdf.** {
    kotlinx.serialization.KSerializer Companion;
}
-keep class com.example.data.pdf.NormRect { *; }
-keep class com.example.data.pdf.SignaturePoint { *; }
-keep class com.example.data.pdf.SignatureStroke { *; }

# Keep Kotlinx Serialization GitHub update metadata models
-keepclassmembers class com.example.data.update.** {
    kotlinx.serialization.KSerializer Companion;
}
-keep class com.example.data.update.GitHubReleaseDto { *; }
-keep class com.example.data.update.GitHubReleaseAssetDto { *; }
-keep class com.example.data.update.AppUpdateManifest { *; }

