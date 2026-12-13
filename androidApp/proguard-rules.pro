# Glance looks up ActionCallback implementations and widget classes by name.
-keep class * implements androidx.glance.appwidget.action.ActionCallback { *; }
-keep class * extends androidx.glance.appwidget.GlanceAppWidget { *; }
-keep class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver { *; }
-keep class com.quadrant.app.notify.** { *; }
# Keep enum names used as stored keys readable in stack traces.
-keepnames class com.quadrant.app.data.** { *; }

# MediaPipe's generated protos reference protobuf annotation classes that are compile-time
# only; they are never needed at runtime, so R8 may ignore them.
-dontwarn com.google.protobuf.**
# The LLM runtime's optional image input; we only send text, and the classes aren't shipped.

# PDFBox for Android loads fonts, filters and resources by name, and refers to optional
# JPEG 2000 support that isn't shipped.
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-dontwarn com.gemalto.jp2.**
-dontwarn com.tom_roush.pdfbox.filter.JPXFilter

# The offline speech recogniser reaches its native library through JNA, by name.
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class org.vosk.** { *; }
-dontwarn java.awt.**

# 7.3.1: Quado's page is one very large composable. R8 inlined its helpers (the answer box, the
# @ list, the chips) into it until ART's verifier rejected the class at start ("VerifyError …
# AssistantScreenKt"). Kept as methods, they stay out of it. Phase B moved the chips and the
# answer box, then Quado's page itself (2026-11-23), into the shared ui module (com.quadrant.ui),
# so the rules follow them there.
-keepclassmembers,allowobfuscation,allowshrinking class com.quadrant.ui.AssistantScreenKt { *; }
-keepclassmembers,allowobfuscation,allowshrinking class com.quadrant.ui.QuadoChatsPanelKt { *; }
-keepclassmembers,allowobfuscation,allowshrinking class com.quadrant.app.ui.QuadoHostAndroidKt { *; }
-keepclassmembers,allowobfuscation,allowshrinking class com.quadrant.app.ui.AndroidQuadoHost { *; }
-keepclassmembers,allowobfuscation,allowshrinking class com.quadrant.ui.MentionChipsKt { *; }
-keepclassmembers,allowobfuscation,allowshrinking class com.quadrant.ui.ReplyBoxKt { *; }

# Quado's model engine: JNI finds these by name (src/main/cpp/quado_llama.cpp).
-keep class com.quadrant.app.assist.LlamaNative { native <methods>; }
-keep interface com.quadrant.app.assist.LlamaNative$Sink { *; }
-keep class * implements com.quadrant.app.assist.LlamaNative$Sink { *; }
