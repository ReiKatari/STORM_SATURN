package com.stormsaturn.emulator.ui.settings

import android.content.Context
import java.io.File
import java.security.MessageDigest

/**
 * Pure Kotlin transpiler converting RetroArch GLSL single-file shaders (.glsl) and multi-pass
 * presets (.glslp) into valid #version 450 Slang (.slang / .slangp) consumable by librashader
 * on Vulkan & OpenGL ES 3.2. Also applies Pass #0 filter (Nearest/Linear) and scale (1x..5x)
 * overrides cleanly via content-addressed wrapper presets in app cache.
 */
object RetroArchGlslToSlangConverter {

    private data class ShaderParam(
        val name: String,
        val pragmaLine: String,
        val defaultVal: String,
    )

    private data class VaryingDecl(
        val type: String,
        val name: String,
    )

    private val PRAGMA_PARAM_RE = Regex(
        """^\s*#pragma\s+parameter\s+([A-Za-z_][A-Za-z0-9_]*)\s+"([^"]*)"\s+([^\s]+)(.*)$""",
    )
    private val VARYING_RE = Regex(
        """^\s*(?:COMPAT_VARYING|varying)\s+(?:COMPAT_PRECISION\s+|highp\s+|mediump\s+|lowp\s+)*([A-Za-z0-9_]+)\s+([^;]+);""",
    )
    private val SAMPLER_RE = Regex(
        """^\s*uniform\s+(?:COMPAT_PRECISION\s+|highp\s+|mediump\s+|lowp\s+)*sampler2D\s+([A-Za-z_][A-Za-z0-9_]*)\s*;""",
    )
    private val UNIFORM_DECL_RE = Regex(
        """^\s*uniform\s+(?:COMPAT_PRECISION\s+|highp\s+|mediump\s+|lowp\s+)*[A-Za-z0-9_]+\s+([A-Za-z_][A-Za-z0-9_]*)\s*(?:\[[^\]]*\])?\s*;""",
    )
    private val ATTR_DECL_RE = Regex(
        """^\s*(?:attribute|COMPAT_ATTRIBUTE|in)\s+(?:COMPAT_PRECISION\s+|highp\s+|mediump\s+|lowp\s+)*[A-Za-z0-9_]+\s+([A-Za-z_][A-Za-z0-9_]*)\s*;""",
    )
    private val OUT_FRAGCOLOR_RE = Regex(
        """^\s*(?:layout\([^)]*\)\s+)?out\s+(?:COMPAT_PRECISION\s+|highp\s+|mediump\s+|lowp\s+)*vec4\s+FragColor\s*;""",
    )

    fun convertGlslSource(rawGlsl: String, @Suppress("UNUSED_PARAMETER") shaderName: String = "shader"): String {
        val lines = rawGlsl.replace("\r\n", "\n").split("\n")
        val params = LinkedHashMap<String, ShaderParam>()

        for (line in lines) {
            val pm = PRAGMA_PARAM_RE.matchEntire(line)
            if (pm != null) {
                val pName = pm.groupValues[1]
                val defVal = pm.groupValues[3]
                params[pName] = ShaderParam(pName, line.trim(), defVal)
            }
        }

        val vertexLines = ArrayList<String>()
        val fragmentLines = ArrayList<String>()
        var section = 0 // 0=common, 1=vertex, 2=fragment
        var sectionDepth = -1
        var depth = 0

        for (line in lines) {
            val trimmed = line.trim()
            if (PRAGMA_PARAM_RE.matches(trimmed) ||
                trimmed.startsWith("#version") ||
                trimmed.startsWith("#extension") ||
                trimmed.startsWith("#pragma name")
            ) {
                continue
            }

            if (trimmed.startsWith("#if") || trimmed.startsWith("#ifdef") || trimmed.startsWith("#ifndef")) {
                if (section == 0 && (trimmed.contains("defined(VERTEX)") || trimmed == "#ifdef VERTEX")) {
                    section = 1
                    sectionDepth = depth
                    depth++
                    continue
                }
                if (section == 0 && (trimmed.contains("defined(FRAGMENT)") || trimmed == "#ifdef FRAGMENT")) {
                    section = 2
                    sectionDepth = depth
                    depth++
                    continue
                }
                depth++
            } else if (trimmed.startsWith("#elif")) {
                if (depth - 1 == sectionDepth) {
                    if (trimmed.contains("defined(FRAGMENT)") || trimmed.contains("FRAGMENT")) {
                        section = 2
                        continue
                    } else if (trimmed.contains("defined(VERTEX)") || trimmed.contains("VERTEX")) {
                        section = 1
                        continue
                    }
                }
            } else if (trimmed.startsWith("#else")) {
                if (depth - 1 == sectionDepth && section != 0) {
                    section = if (section == 1) 2 else 1
                    continue
                }
            } else if (trimmed.startsWith("#endif")) {
                depth = (depth - 1).coerceAtLeast(0)
                if (section != 0 && depth == sectionDepth) {
                    section = 0
                    sectionDepth = -1
                    continue
                }
            }

            when (section) {
                1 -> vertexLines.add(line)
                2 -> fragmentLines.add(line)
                else -> {
                    vertexLines.add(line)
                    fragmentLines.add(line)
                }
            }
        }

        val hasSeparateVertex = vertexLines.any { it.contains("gl_Position") }
        val cleanVtxSrc = if (hasSeparateVertex) vertexLines else listOf(
            "void main() {",
            "    gl_Position = global.MVP * Position;",
            "    TEX0 = TexCoord;",
            "}",
        )
        val cleanFragSrc = fragmentLines

        val varyings = LinkedHashMap<String, VaryingDecl>()
        val extraSamplers = LinkedHashSet<String>()
        val stdUniforms = setOf(
            "MVPMatrix", "FrameDirection", "FrameCount", "OutputSize",
            "TextureSize", "InputSize", "Texture", "Source",
            "OrigTexture", "OrigTextureSize", "OrigInputSize",
            "PassPrev0Texture", "PassPrev1Texture", "PassPrev2Texture", "PassPrev3Texture",
        )

        fun scanDecls(src: List<String>) {
            for (line in src) {
                val vm = VARYING_RE.matchEntire(line)
                if (vm != null) {
                    val vType = vm.groupValues[1]
                    val names = vm.groupValues[2].split(",").map { it.trim().substringBefore("[").substringBefore(" ") }
                    for (n in names) {
                        if (n.isNotBlank() && !varyings.containsKey(n)) {
                            varyings[n] = VaryingDecl(vType, n)
                        }
                    }
                    continue
                }
                val sm = SAMPLER_RE.matchEntire(line)
                if (sm != null) {
                    val sName = sm.groupValues[1]
                    if (sName != "Texture" && sName != "Source" && sName != "OrigTexture") {
                        extraSamplers.add(sName)
                    }
                }
            }
        }
        scanDecls(cleanVtxSrc)
        scanDecls(cleanFragSrc)
        if (!hasSeparateVertex && !varyings.containsKey("TEX0") && !varyings.containsKey("vTexCoord")) {
            varyings["TEX0"] = VaryingDecl("vec2", "TEX0")
        }

        fun stripAndRewriteBody(src: List<String>, isFrag: Boolean): String {
            val out = StringBuilder()
            var skipParameterMacroElse = false
            var inParamIfdef = false
            for (line in src) {
                val t = line.trim()
                if (t.startsWith("precision ") ||
                    t.startsWith("#define COMPAT_") ||
                    t.startsWith("#define texture2D") ||
                    t.startsWith("#define texture(") ||
                    t.startsWith("#define FragColor") ||
                    VARYING_RE.matches(t) ||
                    SAMPLER_RE.matches(t) ||
                    ATTR_DECL_RE.matches(t) ||
                    OUT_FRAGCOLOR_RE.matches(t)
                ) {
                    continue
                }
                if (t == "#ifdef PARAMETER_UNIFORM" || t == "#if defined(PARAMETER_UNIFORM)") {
                    inParamIfdef = true
                    skipParameterMacroElse = false
                    continue
                }
                if (inParamIfdef && t == "#else") {
                    skipParameterMacroElse = true
                    continue
                }
                if (inParamIfdef && t == "#endif") {
                    inParamIfdef = false
                    skipParameterMacroElse = false
                    continue
                }
                if (skipParameterMacroElse || (inParamIfdef && t.startsWith("uniform "))) {
                    continue
                }
                val um = UNIFORM_DECL_RE.matchEntire(t)
                if (um != null) {
                    val uName = um.groupValues[1]
                    if (uName in stdUniforms || params.containsKey(uName)) {
                        continue
                    }
                }
                var rewritten = line
                for (pName in params.keys) {
                    rewritten = rewritten.replace(Regex("""\b${Regex.escape(pName)}\b"""), "params.$pName")
                }
                if (isFrag) {
                    rewritten = rewritten
                        .replace(Regex("""\bTexCoord\b"""), "vTexCoordShim")
                        .replace(Regex("""\bgl_FragColor\b"""), "FragColor")
                        .replace(Regex("""\bCOMPAT_OUTPUT\b"""), "FragColor")
                }
                out.append(rewritten).append('\n')
            }
            return out.toString()
        }

        val vtxBody = stripAndRewriteBody(cleanVtxSrc, isFrag = false)
        val fragBody = stripAndRewriteBody(cleanFragSrc, isFrag = true)

        val sb = StringBuilder()
        sb.append("#version 450\n\n")
        sb.append("layout(std140, set = 0, binding = 0) uniform UBO {\n")
        sb.append("    mat4 MVP;\n")
        sb.append("} global;\n\n")

        sb.append("layout(push_constant) uniform Push {\n")
        sb.append("    vec4 SourceSize;\n")
        sb.append("    vec4 OriginalSize;\n")
        sb.append("    vec4 OutputSize;\n")
        sb.append("    uint FrameCount;\n")
        for (p in params.values) {
            sb.append("    float ").append(p.name).append(";\n")
        }
        sb.append("} params;\n\n")

        for (p in params.values) {
            sb.append(p.pragmaLine).append('\n')
        }
        if (params.isNotEmpty()) sb.append('\n')

        sb.append("#define MVPMatrix global.MVP\n")
        sb.append("#define TextureSize params.SourceSize.xy\n")
        sb.append("#define InputSize params.SourceSize.xy\n")
        sb.append("#define OutputSize params.OutputSize.xy\n")
        sb.append("#define OrigTextureSize params.OriginalSize.xy\n")
        sb.append("#define OrigInputSize params.OriginalSize.xy\n")
        sb.append("#define FrameCount int(params.FrameCount)\n")
        sb.append("#define FrameDirection 1\n")
        sb.append("#define COMPAT_TEXTURE(c, d) texture(c, d)\n")
        sb.append("#define texture2D(c, d) texture(c, d)\n")
        sb.append("#define COMPAT_PRECISION\n\n")

        sb.append("#pragma stage vertex\n")
        sb.append("layout(location = 0) in vec4 Position;\n")
        sb.append("layout(location = 1) in vec2 TexCoord;\n")
        sb.append("#define VertexCoord Position\n")
        sb.append("#define COLOR vec4(1.0)\n")
        sb.append("#define LUTTexCoord vec4(TexCoord, 0.0, 1.0)\n")
        var loc = 0
        for (v in varyings.values) {
            sb.append("layout(location = ").append(loc++).append(") out ").append(v.type).append(' ').append(v.name).append(";\n")
        }
        sb.append("layout(location = ").append(loc).append(") out vec2 stormFallbackTexCoord;\n\n")
        sb.append(
            vtxBody.replace(Regex("""void\s+main\s*\(\s*(?:void)?\s*\)\s*\{""")) { m ->
                "${m.value}\n    stormFallbackTexCoord = TexCoord;"
            },
        )
        sb.append("\n#pragma stage fragment\n")
        sb.append("layout(set = 0, binding = 2) uniform sampler2D Source;\n")
        sb.append("#define Texture Source\n")
        var texBinding = 3
        for (es in extraSamplers) {
            sb.append("layout(set = 0, binding = ").append(texBinding++).append(") uniform sampler2D ").append(es).append(";\n")
        }
        loc = 0
        for (v in varyings.values) {
            sb.append("layout(location = ").append(loc++).append(") in ").append(v.type).append(' ').append(v.name).append(";\n")
        }
        sb.append("layout(location = ").append(loc).append(") in vec2 stormFallbackTexCoord;\n")
        sb.append("#define vTexCoordShim stormFallbackTexCoord\n")
        sb.append("layout(location = 0) out vec4 FragColor;\n\n")
        sb.append(fragBody)
        return sb.toString()
    }

    fun convertGlslFile(
        glslFile: File,
        outDir: File,
        filterOverride: String = "default",
        scaleOverride: String = "default",
    ): File {
        outDir.mkdirs()
        val base = glslFile.nameWithoutExtension
        val slangFile = File(outDir, "$base.slang")
        slangFile.writeText(convertGlslSource(glslFile.readText(Charsets.UTF_8), base), Charsets.UTF_8)

        val filterLine = when (filterOverride.lowercase()) {
            "linear" -> "filter_linear0 = \"true\"\n"
            "nearest" -> "filter_linear0 = \"false\"\n"
            else -> "filter_linear0 = \"false\"\n"
        }
        val scaleLines = scaleLinesForOverride(scaleOverride, defaultViewport = true)
        val slangpFile = File(outDir, "$base.slangp")
        slangpFile.writeText(
            "shaders = \"1\"\nshader0 = \"${slangFile.name}\"\n$filterLine$scaleLines",
            Charsets.UTF_8,
        )
        return slangpFile
    }

    fun convertGlslpPreset(
        glslpFile: File,
        outDir: File,
        filterOverride: String = "default",
        scaleOverride: String = "default",
    ): File {
        outDir.mkdirs()
        val srcDir = glslpFile.parentFile ?: outDir
        val outLines = ArrayList<String>()
        for (rawLine in glslpFile.readLines(Charsets.UTF_8)) {
            val m = Regex("""^(\s*shader(\d+)\s*=\s*)"?([^"\r\n#]+)"?(.*)$""").matchEntire(rawLine)
            if (m != null) {
                val prefix = m.groupValues[1]
                val rawPath = m.groupValues[3].trim().replace('\\', '/')
                val suffix = m.groupValues[4]
                val refFile = File(srcDir, rawPath)
                if (refFile.isFile && rawPath.endsWith(".glsl", ignoreCase = true)) {
                    val relOut = rawPath.replace(Regex("""\.glsl$""", RegexOption.IGNORE_CASE), ".slang")
                    val targetSlang = if (outDir.canonicalFile == srcDir.canonicalFile) {
                        File(refFile.parentFile ?: outDir, "${refFile.nameWithoutExtension}.slang")
                    } else {
                        val safeRel = relOut.split('/').filter { it.isNotBlank() && it != "." && it != ".." }.joinToString("/")
                        File(outDir, safeRel).apply { parentFile?.mkdirs() }
                    }
                    targetSlang.writeText(
                        convertGlslSource(refFile.readText(Charsets.UTF_8), refFile.nameWithoutExtension),
                        Charsets.UTF_8,
                    )
                    outLines.add("""$prefix"${targetSlang.invariantSeparatorsPath}"$suffix""")
                    continue
                }
            }
            outLines.add(rewritePresetRelativePaths(rawLine, srcDir))
        }
        val rewritten = applyPass0Overrides(outLines, filterOverride, scaleOverride)
        val slangpFile = File(outDir, "${glslpFile.nameWithoutExtension}.slangp")
        slangpFile.writeText(rewritten.joinToString("\n") + "\n", Charsets.UTF_8)
        return slangpFile
    }

    fun resolvePlayableSlangpPath(
        context: Context,
        rawFilePath: String,
        filterOverride: String = "default",
        scaleOverride: String = "default",
    ): String? {
        val rawFile = File(rawFilePath)
        if (!rawFile.isFile) return null
        val normFilter = filterOverride.trim().lowercase().ifBlank { "default" }
        val normScale = scaleOverride.trim().lowercase().ifBlank { "default" }
        val ext = rawFile.extension.lowercase()

        if (ext == "slangp" && normFilter == "default" && normScale == "default") {
            return rawFile.absolutePath
        }

        val key = "${rawFile.absolutePath}|${rawFile.lastModified()}|${rawFile.length()}|$normFilter|$normScale"
        val hash = sha1Hex(key).take(16)
        val outDir = File(context.cacheDir, "retroarch-transpiled/$hash").apply { mkdirs() }

        return runCatching {
            when (ext) {
                "glsl" -> convertGlslFile(rawFile, outDir, normFilter, normScale).absolutePath
                "glslp" -> convertGlslpPreset(rawFile, outDir, normFilter, normScale).absolutePath
                "slang" -> {
                    val filterLine = when (normFilter) {
                        "linear" -> "filter_linear0 = \"true\"\n"
                        else -> "filter_linear0 = \"false\"\n"
                    }
                    val scaleLines = scaleLinesForOverride(normScale, defaultViewport = true)
                    val wrapper = File(outDir, "${rawFile.nameWithoutExtension}.slangp")
                    wrapper.writeText(
                        "shaders = \"1\"\nshader0 = \"${rawFile.invariantSeparatorsPath}\"\n$filterLine$scaleLines",
                        Charsets.UTF_8,
                    )
                    wrapper.absolutePath
                }
                "slangp" -> {
                    val srcDir = rawFile.parentFile ?: outDir
                    val srcLines = rawFile.readLines(Charsets.UTF_8).map { line ->
                        rewritePresetRelativePaths(line, srcDir)
                    }
                    val wrapper = File(outDir, rawFile.name)
                    wrapper.writeText(
                        applyPass0Overrides(srcLines, normFilter, normScale).joinToString("\n") + "\n",
                        Charsets.UTF_8,
                    )
                    wrapper.absolutePath
                }
                else -> rawFile.takeIf { it.isFile }?.absolutePath
            }
        }.getOrNull()
    }

    internal fun scaleLinesForOverride(scaleOverride: String, defaultViewport: Boolean): String {
        val norm = scaleOverride.trim().lowercase()
        val factor = when {
            norm.endsWith("x") -> norm.dropLast(1).toFloatOrNull()
            else -> norm.toFloatOrNull()
        }
        return if (factor != null && factor >= 1f && factor <= 8f) {
            "scale_type0 = \"source\"\nscale0 = \"${String.format(java.util.Locale.US, "%.1f", factor)}\"\n"
        } else if (defaultViewport) {
            "scale_type0 = \"viewport\"\n"
        } else {
            ""
        }
    }

    internal fun applyPass0Overrides(
        lines: List<String>,
        filterOverride: String,
        scaleOverride: String,
    ): List<String> {
        val normFilter = filterOverride.trim().lowercase()
        val normScale = scaleOverride.trim().lowercase()
        val filterVal = when (normFilter) {
            "nearest" -> "false"
            "linear" -> "true"
            else -> null
        }
        val scaleFactor = when {
            normScale.endsWith("x") -> normScale.dropLast(1).toFloatOrNull()
            normScale != "default" && normScale.isNotBlank() -> normScale.toFloatOrNull()
            else -> null
        }?.takeIf { it >= 1f && it <= 8f }

        val out = ArrayList<String>(lines.size + 4)
        var sawFilter0 = false
        var sawScaleType0 = false
        var sawScale0 = false
        for (line in lines) {
            val trimmed = line.trim()
            when {
                filterVal != null && trimmed.startsWith("filter_linear0") && trimmed.contains("=") -> {
                    out.add("filter_linear0 = \"$filterVal\"")
                    sawFilter0 = true
                }
                scaleFactor != null && trimmed.startsWith("scale_type0") && trimmed.contains("=") -> {
                    out.add("scale_type0 = \"source\"")
                    sawScaleType0 = true
                }
                scaleFactor != null && (trimmed.startsWith("scale0") || trimmed.startsWith("scale_x0")) && trimmed.contains("=") -> {
                    val s = String.format(java.util.Locale.US, "%.1f", scaleFactor)
                    out.add(if (trimmed.startsWith("scale_x0")) "scale_x0 = \"$s\"" else "scale0 = \"$s\"")
                    sawScale0 = true
                }
                else -> out.add(line)
            }
        }
        if (filterVal != null && !sawFilter0) {
            out.add("filter_linear0 = \"$filterVal\"")
        }
        if (scaleFactor != null) {
            val s = String.format(java.util.Locale.US, "%.1f", scaleFactor)
            if (!sawScaleType0) out.add("scale_type0 = \"source\"")
            if (!sawScale0) out.add("scale0 = \"$s\"")
        }
        return out
    }

    private fun rewritePresetRelativePaths(line: String, srcDir: File): String {
        val mShader = Regex("""^(\s*[A-Za-z_][A-Za-z0-9_]*\s*=\s*)"?([^"\r\n#]+)"?(.*)$""").matchEntire(line)
        if (mShader != null) {
            val raw = mShader.groupValues[2].trim().replace('\\', '/')
            if (raw.contains('/') || raw.contains('.')) {
                val target = File(raw).let { if (it.isAbsolute) it else File(srcDir, raw) }
                if (target.isFile) {
                    return """${mShader.groupValues[1]}"${target.invariantSeparatorsPath}"${mShader.groupValues[3]}"""
                }
            }
        }
        return line
    }

    private fun sha1Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
