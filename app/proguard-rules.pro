# Firebase / Firestore models are read reflectively; keep their field names.
-keepattributes Signature
-keepclassmembers class com.tarek.tekanet.data.model.** { *; }

# ZXing
-keep class com.google.zxing.** { *; }

# Anything Android itself builds by name: services, receivers, the widget provider.
-keep class * extends android.app.Service
-keep class * extends android.content.BroadcastReceiver
-keep class * extends android.appwidget.AppWidgetProvider
-keep class * extends android.app.Application
-keep class * extends android.app.Activity

# Keep the annotations the reflection in Firebase and Room looks for.
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# Firebase Auth reports errors by these class names.
-keep class com.google.firebase.auth.** { *; }

# The no-arg constructor Firestore calls when it turns a document into a class.
-keepclassmembers class com.tarek.tekanet.data.model.** { <init>(); }
