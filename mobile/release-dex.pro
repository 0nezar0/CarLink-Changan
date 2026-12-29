# Enable R8 shrinking so the release APK targets a single classes.dex for Android 4.4.2 (API 19),
# while keeping -dontobfuscate so stack traces, reflection, and JNI signatures stay intact.
-dontoptimize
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

# Keep Conscrypt native bridge & TLS provider classes used by AirPlay/AA on API 19
-keep class org.conscrypt.** { *; }

# Keep BouncyCastle JCE/JCACrypto providers and key/cert factories referenced dynamically by name
-keep class org.bouncycastle.jce.provider.BouncyCastleProvider { *; }
-keep class org.bouncycastle.jcajce.provider.** { *; }
-keep class org.bouncycastle.jce.provider.** { *; }

# Keep Protobuf message classes & builders used by Android Auto (autoreceiver)
-keep class * extends com.google.protobuf.GeneratedMessageV3 { *; }
-keep class * extends com.google.protobuf.GeneratedMessageLite { *; }
-keep class * extends com.google.protobuf.AbstractMessage { *; }
-keep class * extends com.google.protobuf.ProtocolMessageEnum { *; }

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

# Keep CarLink legacy UI, AutoKit, and AI Box classes
-keep class com.carlink.legacy.** { *; }

# Keep DiPlay / OpenHeadUnit reflection & callback entry points
-keep class com.shilapi.xcertplay.DiPlayApplication { *; }
-keep class com.andrerinas.openheadunit.App { *; }

# Conscrypt's platform socket adapters refer to hidden types on the Android versions they support.
-dontwarn com.android.org.conscrypt.SSLParametersImpl
-dontwarn org.apache.harmony.xnet.provider.jsse.SSLParametersImpl
-dontwarn org.conscrypt.**

# AndroidX still contains the deprecated API 23 fingerprint adapter, which DiPlay does not invoke.
-dontwarn android.hardware.fingerprint.FingerprintManager
-dontwarn android.hardware.fingerprint.FingerprintManager$AuthenticationCallback
-dontwarn android.hardware.fingerprint.FingerprintManager$AuthenticationResult
-dontwarn android.hardware.fingerprint.FingerprintManager$CryptoObject

# Bouncy Castle also contains desktop-Java JNDI/LDAP classes not present on Android.
-dontwarn javax.naming.**
-dontwarn java.lang.instrument.**
-dontwarn org.bouncycastle.**
-dontwarn org.slf4j.**
-dontwarn com.google.protobuf.**
