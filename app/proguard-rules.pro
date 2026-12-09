# JNI: keep the bridge and every native method.
-keep class com.myai.inference.llama.LlamaBridge { *; }
-keepclasseswithmembernames class * { native <methods>; }
