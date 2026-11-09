# youtubedl-android: a könyvtár a Jacksont reflexióval használja (ObjectMapper),
# és a saját osztályait név szerint tölti be.
-keep class com.yausername.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-dontwarn com.fasterxml.jackson.**
-dontwarn java.beans.**
-dontwarn org.w3c.dom.bootstrap.**
-dontwarn org.apache.commons.**

# A Python/FFmpeg kicsomagolása (youtubedl-android ZipUtils) Apache Commons Compresst használ,
# amely a ZIP-kiegészítő mezők osztályait reflexióval példányosítja.
-keep class org.apache.commons.compress.** { *; }
-keep class org.apache.commons.io.** { *; }
-dontwarn org.tukaani.xz.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**
-dontwarn org.objectweb.asm.**
