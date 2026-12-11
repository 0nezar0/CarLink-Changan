package com.carlink.core.diagnostics

import android.content.Context
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * The command lists of the FCE firmware's source, key and audio services, read from the car's own
 * apps, as [EventLog] lines tagged "FCE". Read only: classes are loaded without running them, no
 * object is created and no service is called.
 *
 * Why: the CS75 Plus 2023 keeps a stack of audio sources (`car_front_source_stack=btaudio`) in
 * `com.fce.misc.proxy.source.ISourceCtrl`. The wheel keys and the sound go to the source in front.
 * CarLink can only ask to be that source once it knows the service's commands and their arguments,
 * and the constants (source names) the car's apps pass. These lines are that list.
 */
object FceInterfaces {
    private const val TAG = FceProbe.TAG
    private const val MAX_CLASSES = 60
    private const val MAX_MEMBERS = 40

    /** The services' interfaces, and the packages under which their helper classes live. */
    val INTERFACES = listOf(
        "com.fce.misc.proxy.source.ISourceCtrl",
        "com.fce.misc.proxy.source.ISourceMsg",
        "com.fce.misc.proxy.input.IMiscInput",
        "com.fce.misc.proxy.audio.IMiscAudio",
        "com.fce.proxy.bluetooth.aidl.IBtMediaCtrl",
    )
    val CLASS_PREFIXES = listOf("com.fce.misc.proxy.source", "com.fce.misc.proxy.input", "com.fce.misc.proxy.audio")

    /** Apps of the car that may carry those classes, the most likely first. */
    val PACKAGES = listOf(
        "com.fce.misc.service", "com.fce.music", "com.fce.radio", "com.fce.radioserver", "com.fce.launcher",
        "com.fce.mediaservice", "com.fce.bt", "com.fce.btservice", "com.fce.fcesettings", "com.android.fcesystemui",
    )

    /** "activateSource(int, String): boolean", with simple type names, so the line reads like the AIDL. */
    fun signature(name: String, parameters: List<Class<*>>, returns: Class<*>): String =
        "$name(${parameters.joinToString(", ") { it.simpleName }}): ${returns.simpleName}"

    /** "TRANSACTION_activateSource=3" from a Stub's static fields. */
    fun transactions(fields: Map<String, Any?>): List<String> =
        fields.filterKeys { it.startsWith("TRANSACTION_") }.entries
            .sortedBy { (it.value as? Int) ?: Int.MAX_VALUE }
            .map { "${it.key.removePrefix("TRANSACTION_")}=${it.value}" }

    fun report(app: Context) {
        val loaders = PACKAGES.mapNotNull { pkg ->
            runCatching {
                pkg to app.createPackageContext(pkg, Context.CONTEXT_INCLUDE_CODE or Context.CONTEXT_IGNORE_SECURITY).classLoader
            }.getOrNull()
        }
        if (loaders.isEmpty()) { EventLog.add(TAG, "interfaces: no car app could be opened"); return }
        val seenTypes = HashSet<String>()
        INTERFACES.forEach { name -> describeInterface(name, loaders, seenTypes) }
        constants(app, loaders)
    }

    private fun find(name: String, loaders: List<Pair<String, ClassLoader>>): Pair<String, Class<*>>? =
        loaders.firstNotNullOfOrNull { (pkg, loader) -> runCatching { pkg to Class.forName(name, false, loader) }.getOrNull() }

    private fun describeInterface(name: String, loaders: List<Pair<String, ClassLoader>>, seen: MutableSet<String>, depth: Int = 0) {
        if (!seen.add(name)) return
        val (pkg, type) = find(name, loaders) ?: run { EventLog.add(TAG, "interface $name: not found"); return }
        EventLog.add(TAG, "interface $name (from $pkg)")
        val methods = type.declaredMethods.filter { Modifier.isAbstract(it.modifiers) }.sortedBy { it.name }
        methods.take(MAX_MEMBERS).forEach { m: Method ->
            EventLog.add(TAG, "  " + signature(m.name, m.parameterTypes.toList(), m.returnType))
        }
        if (methods.size > MAX_MEMBERS) EventLog.add(TAG, "  +${methods.size - MAX_MEMBERS} more")
        // The Stub's numbers say which call is which on the wire; reading them initializes only the Stub.
        runCatching {
            val stub = Class.forName("$name\$Stub", false, type.classLoader)
            val numbers = stub.declaredFields.filter { Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType }
                .associate { f -> f.isAccessible = true; f.name to f.getInt(null) }
            transactions(numbers).takeIf { it.isNotEmpty() }?.let { EventLog.add(TAG, "  codes: " + it.joinToString(", ")) }
        }
        // Callback and data types the commands take, one level down: their own command lists.
        if (depth == 0) {
            methods.flatMap { it.parameterTypes.toList() }.filter { it.isInterface && it.name.startsWith("com.fce") }
                .map { it.name }.distinct().forEach { describeInterface(it, loaders, seen, depth + 1) }
        }
    }

    /** Constants of the source, input and audio classes, such as the source names the car's apps pass. */
    @Suppress("DEPRECATION")
    private fun constants(app: Context, loaders: List<Pair<String, ClassLoader>>) {
        val names = loaders.flatMap { (pkg, _) ->
            runCatching {
                val apk = app.packageManager.getApplicationInfo(pkg, 0).sourceDir
                dalvik.system.DexFile(apk).entries().toList()
            }.getOrDefault(emptyList())
        }.filter { n -> CLASS_PREFIXES.any { n.startsWith("$it.") } && !n.contains("\$Stub") }.distinct().sorted()
        if (names.isEmpty()) { EventLog.add(TAG, "constants: no class list readable"); return }
        names.take(MAX_CLASSES).forEach { name ->
            val type = find(name, loaders)?.second ?: return@forEach
            val fields = type.declaredFields.filter {
                Modifier.isStatic(it.modifiers) && Modifier.isFinal(it.modifiers) &&
                    (it.type.isPrimitive || it.type == String::class.java)
            }
            if (type.isInterface || fields.isEmpty()) { EventLog.add(TAG, "class $name"); return@forEach }
            val values = runCatching {
                fields.take(MAX_MEMBERS).map { f -> f.isAccessible = true; "${f.name}=${CarKeyWatch.value(f.get(null))}" }
            }.getOrElse { listOf("<unreadable>") }
            EventLog.add(TAG, "class $name: " + values.joinToString(", "))
        }
        if (names.size > MAX_CLASSES) EventLog.add(TAG, "classes +${names.size - MAX_CLASSES} more")
    }
}
