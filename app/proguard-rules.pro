# Release builds are shrunk and optimised. Names are kept readable, so a crash log sent by a friend still makes sense.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable,Signature,*Annotation*,InnerClasses,EnclosingMethod

# NewPipeExtractor runs the sites' JavaScript with Rhino, which finds its classes by reflection
-keep class org.schabi.newpipe.extractor.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.**
-dontwarn org.mozilla.classfile.**
# its protobuf-lite messages are read by field name
-keep class * extends com.google.protobuf.GeneratedMessageLite { *; }

# optional pieces these libraries mention but do not need on Android
-dontwarn java.beans.**
-dontwarn javax.script.**
-dontwarn jdk.dynalink.**
-dontwarn com.google.re2j.**
-dontwarn org.jsoup.helper.Re2jRegex**
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
