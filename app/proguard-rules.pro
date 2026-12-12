# Keep code transparent (no name obfuscation) while still shrinking unused code/resources
-dontobfuscate

# Keep all sherpa-onnx JNI classes, fields, and native methods intact
-keep class com.k2fsa.sherpa.onnx.** { *; }
-dontwarn org.apache.commons.compress.**
