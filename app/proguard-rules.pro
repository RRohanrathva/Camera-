-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-keep class org.opencv.** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.protobuf.**
-dontwarn javax.annotation.processing.**
-dontwarn javax.lang.model.**

# Graph.<clinit> calls FluentLogger.forEnclosingClass(), which needs its caller's
# stack frame to survive R8. Inlining/renaming this path broke release 3.4.
-keep class com.google.common.flogger.** { *; }
-keepattributes SourceFile,LineNumberTable,EnclosingMethod,InnerClasses
