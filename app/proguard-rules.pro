# JNI resolves class, method and field names by string. The speech and GenAI
# AARs do not supply matching consumer rules. Keep their bridge APIs stable.
-keep class com.k2fsa.sherpa.onnx.** { *; }
-keep class ai.onnxruntime.genai.** { *; }
-keep class org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
-keep class * extends com.sun.jna.Structure { *; }
-keep class * implements com.sun.jna.Library { *; }
# Only JNA's desktop-only AWT adapter refers to these types.
-dontwarn java.awt.Component
-dontwarn java.awt.GraphicsEnvironment
-dontwarn java.awt.HeadlessException
-dontwarn java.awt.Window
# Android uses reflection to construct this service for bound clients.
-keep class vn.jovi.assistant.JoviRecognitionService { *; }
