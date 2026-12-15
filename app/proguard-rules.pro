# SQLCipher uses JNI callbacks into these classes.
-keep class net.zetetic.database.** { *; }
-keep class net.zetetic.database.sqlcipher.** { *; }
# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keep,includedescriptorclasses class app.localwealth.**$$serializer { *; }
-keepclassmembers class app.localwealth.** { *** Companion; }
-keepclasseswithmembers class app.localwealth.** { kotlinx.serialization.KSerializer serializer(...); }
# MediaPipe / LiteRT
-keep class com.google.mediapipe.** { *; }
-dontwarn com.google.mediapipe.**
-keep class com.google.ai.edge.** { *; }
-dontwarn com.google.ai.edge.**
-dontwarn com.tom_roush.**
-keep class com.tom_roush.pdfbox.** { *; }
