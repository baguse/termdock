# Keep native JNI methods and callbacks
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# ConnectBot termlib JNI callbacks
-keep class org.connectbot.terminal.** { *; }
-dontwarn org.connectbot.terminal.**

# Local shell JNI
-keep class id.my.baguse.termdock.integrations.localshell.** { *; }

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class id.my.baguse.termdock.**$$serializer { *; }
-keepclassmembers class id.my.baguse.termdock.** {
    *** Companion;
}

# SSHJ + BouncyCastle + EdDSA (loaded via reflection/ServiceLoader)
-keep class net.schmizz.sshj.** { *; }
-keep class com.hierynomus.sshj.** { *; }
-keep class org.bouncycastle.** { *; }
-keep class net.i2p.crypto.eddsa.** { *; }
-dontwarn net.schmizz.sshj.**
-dontwarn com.hierynomus.**
-dontwarn org.bouncycastle.**
-dontwarn net.i2p.crypto.eddsa.**
-dontwarn javax.naming.**
-dontwarn javax.crypto.KEM
-dontwarn java.lang.management.**
-dontwarn org.slf4j.impl.**
-dontwarn com.jcraft.jzlib.**

# Koin & Room
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class org.koin.** { *; }
-dontwarn org.koin.**
