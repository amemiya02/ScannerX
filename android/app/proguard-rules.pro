# PDFBox loads some classes reflectively and ships optional crypto/JPEG2000 hooks.
-keep class com.tom_roush.pdfbox.filter.** { *; }
-keep class com.tom_roush.pdfbox.pdmodel.encryption.** { *; }
-dontwarn com.gemalto.jp2.**
-dontwarn org.bouncycastle.**
-dontwarn org.spongycastle.**
-dontwarn java.awt.**
-dontwarn javax.**

# ML Kit wires its recognizers together through a reflective component registry;
# with R8 optimisations on, the text-recognition component is not found at runtime.
-keep class com.google.mlkit.** { *; }
-keep class com.google.firebase.components.** { *; }
