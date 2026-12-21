# Release shrinking (0.19.1.6). Native code and libraries that look classes up by name keep their names.
-keepclasseswithmembernames,includedescriptorclasses class * { native <methods>; }
-keep class app.tirgumlive.** { *; }
-keep class com.k2fsa.** { *; }
-keep class org.conscrypt.** { *; }
-keep class com.google.ai.edge.litertlm.** { *; }
-dontwarn **
-dontobfuscate
