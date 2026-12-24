# Firebase / Firestore models are read reflectively; keep their field names.
-keepattributes Signature
-keepclassmembers class com.hosny.tekanet.data.model.** { *; }

# ZXing
-keep class com.google.zxing.** { *; }
