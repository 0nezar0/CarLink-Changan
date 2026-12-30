# Full R8 shrinking + optimization so the release APK fits in a single classes.dex
# for safe Android 4.4.2 (API 19) startup, while keeping -dontobfuscate so reflection,
# JNI, and stack traces stay completely intact and readable.
-dontobfuscate
-keepattributes *

# Android components, custom Views, and legacy multidex bootstrap
-keep public class * extends android.app.Application
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.content.ContentProvider
-keep public class * extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}
-keep class androidx.multidex.** { *; }

# Keep all classes containing native (JNI) methods and their native signatures
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
-keep class com.andrerinas.openheadunit.connection.UsbNative { *; }
-keep class com.andrerinas.openheadunit.connection.LegacyHotspotRadio { *; }

# Called or created only from C, so R8 sees no caller: without onTxFrame wired CarPlay cannot start
# (lwip_ncm_relay.c), and without the exception an I2C error is lost (linux_i2c_jni.c).
-keepclassmembers class com.shilapi.xcertplay.network.LwipNcmNative { void onTxFrame(byte[]); }
-keep class com.shilapi.xcertplay.transport.LinuxI2cNativeException { <init>(int, java.lang.String); }
# Started by name through app_process, outside the app.
-keepclasseswithmembers class com.shilapi.xcertplay.** { public static void main(java.lang.String[]); }
-keepclasseswithmembers class com.carlink.legacy.** { public static void main(java.lang.String[]); }

# Keep Conscrypt reflection entry point & native TLS provider classes used by AirPlay/AA on API 19
-keep class org.conscrypt.Conscrypt { *; }
-keep class org.conscrypt.OpenSSLProvider { *; }
-keep class org.conscrypt.NativeCrypto { *; }
-keep class org.conscrypt.Platform { *; }
-keep class * extends javax.net.ssl.SSLContextSpi { *; }

# Keep ONLY the exact BouncyCastle JCA provider classes used by LocalMfiAuthenticationClient
# (EC KeyFactory, X.509 CertificateFactory, NONEwithECDSA Signature). All other BouncyCastle
# crypto (ChaCha20Poly1305, Ed25519, X25519, HKDF, AES-GCM) is called directly and traced by R8.
-keep class org.bouncycastle.jce.provider.BouncyCastleProvider { *; }
-keep class org.bouncycastle.jcajce.provider.asymmetric.EC** { *; }
-keep class org.bouncycastle.jcajce.provider.asymmetric.ec.** { *; }
-keep class org.bouncycastle.jcajce.provider.asymmetric.X509** { *; }
-keep class org.bouncycastle.jcajce.provider.asymmetric.x509.** { *; }
-keep class org.bouncycastle.jcajce.provider.config.** { *; }
-keep class org.bouncycastle.jcajce.provider.util.** { *; }
-keep class org.bouncycastle.jce.provider.BouncyCastleProviderConfiguration { *; }
-keep class org.bouncycastle.jce.provider.X509CertificateObject { *; }

# Protobuf: keep only fields/methods accessed reflectively by GeneratedMessageV3/Lite;
# unused message classes and unused overloads are shrunk away by R8.
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageV3 {
    *** internalGetFieldAccessorTable();
    *** getDefaultInstance();
    *** newBuilder();
}
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite {
    *** dynamicMethod(...);
}

# EnumMap, EnumSet and Enum.valueOf(Class, String) find an enum's constants through values() by name.
-keepclassmembers enum * { public static **[] values(); }
# Called from a web page.
-keepclassmembers class * { @android.webkit.JavascriptInterface <methods>; }

# Keep Parcelable and Serializable contracts
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private static final java.io.ObjectStreamField[] serialPersistentFields;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
    java.lang.Object writeReplace();
    java.lang.Object readResolve();
}

# Keep AIDL interfaces
-keep class * extends android.os.IInterface { *; }

# Keep DiPlay / OpenHeadUnit application & native callback entry points
-keep class com.shilapi.xcertplay.DiPlayApplication { *; }
-keep class com.andrerinas.openheadunit.App { *; }

# Suppress desktop-Java / deprecated-SDK warnings in third-party jars
-dontwarn com.android.org.conscrypt.SSLParametersImpl
-dontwarn org.apache.harmony.xnet.provider.jsse.SSLParametersImpl
-dontwarn org.conscrypt.**
-dontwarn android.hardware.fingerprint.FingerprintManager
-dontwarn android.hardware.fingerprint.FingerprintManager$AuthenticationCallback
-dontwarn android.hardware.fingerprint.FingerprintManager$AuthenticationResult
-dontwarn android.hardware.fingerprint.FingerprintManager$CryptoObject
-dontwarn javax.naming.**
-dontwarn java.lang.instrument.**
-dontwarn org.bouncycastle.**
-dontwarn org.slf4j.**
-dontwarn com.google.protobuf.**

# Newer Android's calls for the car's bars stay in classes of their own: inlined into the service,
# Android 4.4 would meet types it does not know.
-keep class com.carlink.legacy.car.WindowsApi21 { *; }
-keep class com.carlink.legacy.car.TouchReplayApi24 { *; }
