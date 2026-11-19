-optimizationpasses 5
-dontusemixedcaseclassnames
-dontskipnonpubliclibraryclasses
-verbose

-keep class com.example.bthidremote.** { *; }
-keep class org.bouncycastle.** { *; }
-keepattributes *Annotation*,InnerClasses,Signature,EnclosingMethod

-dontwarn javax.**
-dontwarn org.bouncycastle.**
