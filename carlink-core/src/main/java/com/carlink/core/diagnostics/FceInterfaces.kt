package com.carlink.core.diagnostics

import android.content.Context
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * The command lists of the FCE firmware's source and key services, read from the car's own apps, as
 * [EventLog] lines tagged "FCE". Read only: classes are loaded without running their code, no object
 * is created, no method is called and no service is reached. Static and enum constants are read,
 * which runs only the classes' own constant setup.
 *
 * Why: the CS75 Plus 2023 keeps a stack of audio sources (`car_front_source_stack=btaudio`) and sends
 * the wheel keys to the source in front; Android Auto's Next works only after the wheel's Bluetooth
 * button makes Bluetooth that source (2026-12-11). CarLink can ask to be the source, and listen for
 * the keys, only once it knows the commands of `ISourceCtrl`, `IMiscInput` and the helpers the car's
 * apps use (`SourceManager`, `MiscInputManager`, `MiscKeyListener`), and the source names they pass.
 */
object FceInterfaces {
    private const val TAG = FceProbe.TAG
    private const val MAX_CLASSES = 40
    private const val MAX_MEMBERS = 40

    /** The services' interfaces, the source and key ones first. */
    val INTERFACES = listOf(
        "com.fce.misc.proxy.source.ISourceCtrl",
        "com.fce.misc.proxy.source.ISourceMsg",
        "com.fce.misc.proxy.input.IMiscInput",
        "com.fce.misc.proxy.input.IMiscInputListener",
    )

    /** The helpers the car's apps call, and their callbacks. */
    val HELPERS = listOf(
        "com.fce.misc.proxy.source.SourceManager",
        "com.fce.misc.proxy.source.SourceCtrlManager",
        "com.fce.misc.proxy.source.SourceMsgManager",
        "com.fce.misc.proxy.source.SourceCallbackManager",
        "com.fce.misc.proxy.source.SourceCallbacks\$IActivateSourceListener",
        "com.fce.misc.proxy.source.SourceCallbacks\$IDeactivateSourceListener",
        "com.fce.misc.proxy.input.MiscInputManager",
        "com.fce.misc.proxy.input.MiscInputCallbackManager",
        "com.fce.misc.proxy.input.MiscInputCallbacks\$MiscKeyListener",
    )

    /** Classes whose constants may name sources, keys or sound contexts. */
    val CONSTANT_CLASS = Regex("""^com\.fce\.(?:misc\.proxy|proxy|misc|music|radio)\..*(?:Source|Input|Key|Const|Def|Type|Context|Channel|Mode)""")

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

    /** "MEDIA(value=1, name=media)": an enum constant with its own plain fields. */
    fun enumConstant(name: String, fields: List<Pair<String, Any?>>): String =
        if (fields.isEmpty()) name else "$name(${fields.joinToString(", ") { "${it.first}=${CarKeyWatch.value(it.second)}" }})"

    fun report(app: Context) {
        val loaders = PACKAGES.mapNotNull { pkg ->
            runCatching {
                pkg to app.createPackageContext(pkg, Context.CONTEXT_INCLUDE_CODE or Context.CONTEXT_IGNORE_SECURITY).classLoader
            }.getOrNull()
        }
        if (loaders.isEmpty()) { EventLog.add(TAG, "no car app could be opened"); return }
        INTERFACES.forEach { describeInterface(it, loaders) }
        HELPERS.forEach { describeHelper(it, loaders) }
        constants(app, loaders)
    }

    private fun find(name: String, loaders: List<Pair<String, ClassLoader>>): Pair<String, Class<*>>? =
        loaders.firstNotNullOfOrNull { (pkg, loader) -> runCatching { pkg to Class.forName(name, false, loader) }.getOrNull() }

    private fun describeInterface(name: String, loaders: List<Pair<String, ClassLoader>>) {
        val (pkg, type) = find(name, loaders) ?: run { EventLog.add(TAG, "interface $name: not found"); return }
        EventLog.add(TAG, "interface $name (from $pkg)")
        methods(type.declaredMethods.filter { Modifier.isAbstract(it.modifiers) })
        // The Stub's numbers say which call is which on the wire.
        runCatching {
            val stub = Class.forName("$name\$Stub", false, type.classLoader)
            val numbers = stub.declaredFields.filter { Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType }
                .associate { f -> f.isAccessible = true; f.name to f.getInt(null) }
            transactions(numbers).takeIf { it.isNotEmpty() }?.let { EventLog.add(TAG, "  codes: " + it.joinToString(", ")) }
        }
    }

    private fun describeHelper(name: String, loaders: List<Pair<String, ClassLoader>>) {
        val (_, type) = find(name, loaders) ?: run { EventLog.add(TAG, "helper $name: not found"); return }
        EventLog.add(TAG, "helper $name")
        methods(type.declaredMethods.filter { Modifier.isPublic(it.modifiers) })
        staticValues(type)?.let { EventLog.add(TAG, "  constants: $it") }
    }

    private fun methods(list: List<Method>) {
        val lines = list.map { m ->
            (if (Modifier.isStatic(m.modifiers)) "static " else "") + signature(m.name, m.parameterTypes.toList(), m.returnType)
        }.distinct().sorted()
        lines.take(MAX_MEMBERS).forEach { EventLog.add(TAG, "  $it") }
        if (lines.size > MAX_MEMBERS) EventLog.add(TAG, "  +${lines.size - MAX_MEMBERS} more")
    }

    /** Static final numbers and strings of [type], or null when it has none. */
    private fun staticValues(type: Class<*>): String? {
        val fields = type.declaredFields.filter {
            Modifier.isStatic(it.modifiers) && Modifier.isFinal(it.modifiers) && !it.isSynthetic &&
                (it.type.isPrimitive || it.type == String::class.java)
        }
        if (fields.isEmpty()) return null
        return runCatching {
            fields.take(MAX_MEMBERS).joinToString(", ") { f -> f.isAccessible = true; "${f.name}=${CarKeyWatch.value(f.get(null))}" }
        }.getOrElse { "<unreadable>" }
    }

    /** Enum values with their plain fields; enum constants hold no code of their own to run. */
    private fun enumValues(type: Class<*>): String? {
        val constants = runCatching { type.enumConstants?.toList() }.getOrNull() ?: return null
        val own = type.declaredFields.filter { !Modifier.isStatic(it.modifiers) && (it.type.isPrimitive || it.type == String::class.java) }
        return constants.take(MAX_MEMBERS).joinToString(", ") { constant ->
            val values = own.map { f -> f.name to runCatching { f.isAccessible = true; f.get(constant) }.getOrNull() }
            enumConstant((constant as Enum<*>).name, values)
        }
    }

    /** Constants of the classes that may name sources, keys or sound contexts. */
    @Suppress("DEPRECATION")
    private fun constants(app: Context, loaders: List<Pair<String, ClassLoader>>) {
        val names = loaders.flatMap { (pkg, _) ->
            runCatching {
                dalvik.system.DexFile(app.packageManager.getApplicationInfo(pkg, 0).sourceDir).entries().toList()
            }.getOrDefault(emptyList())
        }.filter { CONSTANT_CLASS.containsMatchIn(it) && !it.contains("\$Stub") && !it.matches(Regex(".*\\$\\d+$")) }
            .distinct().sorted()
        if (names.isEmpty()) { EventLog.add(TAG, "constants: no class list readable"); return }
        var shown = 0
        for (name in names) {
            if (shown >= MAX_CLASSES) break
            val type = find(name, loaders)?.second ?: continue
            if (type.isInterface) continue
            val values = (if (type.isEnum) enumValues(type) else staticValues(type)) ?: continue
            EventLog.add(TAG, "constants ${name.removePrefix("com.fce.")}: $values")
            shown++
        }
        EventLog.add(TAG, "constants: $shown of ${names.size} classes")
    }
}
