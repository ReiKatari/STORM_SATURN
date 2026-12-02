package com.stormsaturn.emulator

import com.stormsaturn.emulator.ui.settings.RetroArchGlslToSlangConverter
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class RetroArchGlslToSlangConverterTest {

    @Test
    fun `converts bundled dot glsl to valid slang v450`() {
        val candidatePaths = listOf(
            File("src/main/assets/shaders/dot.glsl"),
            File("app/src/main/assets/shaders/dot.glsl"),
            File("F:/STORM SATURN/app/src/main/assets/shaders/dot.glsl"),
        )
        val dotGlslFile = candidatePaths.firstOrNull { it.isFile }
            ?: error("Bundled dot.glsl not found in ${candidatePaths.map { it.absolutePath }}")

        val slang = RetroArchGlslToSlangConverter.convertGlslSource(
            dotGlslFile.readText(Charsets.UTF_8),
            "dot",
        )

        assertTrue(slang.startsWith("#version 450"))
        assertTrue(slang.contains("#pragma stage vertex"))
        assertTrue(slang.contains("#pragma stage fragment"))
        assertTrue(slang.contains("layout(location = 0) out vec2 TEX0;"))
        assertTrue(slang.contains("layout(location = 1) out vec2 pixel_no;"))
        assertTrue(slang.contains("layout(location = 0) in vec2 TEX0;"))
        assertTrue(slang.contains("layout(location = 1) in vec2 pixel_no;"))
        assertTrue(slang.contains("params.DOT_GAMMA"))
        assertTrue(slang.contains("params.DOT_SHINE"))
        assertTrue(slang.contains("params.DOT_CONTRAST"))
        assertTrue(slang.contains("#define MVPMatrix global.MVP"))
        assertTrue(slang.contains("gl_Position = "))
        assertTrue(slang.contains("FragColor = vec4("))

        assertFalse(slang.contains("attribute vec4"))
        assertFalse(slang.contains("varying vec2"))
        assertFalse(slang.contains("#ifdef PARAMETER_UNIFORM"))
        assertFalse(slang.contains("#else"))
    }

    @Test
    fun `converts glslp preset and applies filter and scale overrides`() {
        val tmpDir = Files.createTempDirectory("saturn_glslp_test").toFile()
        try {
            val passFile = File(tmpDir, "dot.glsl")
            passFile.writeText(
                """
                #if defined(VERTEX)
                attribute vec4 VertexCoord;
                attribute vec4 TexCoord;
                uniform mat4 MVPMatrix;
                varying vec2 TEX0;
                void main() { gl_Position = MVPMatrix * VertexCoord; TEX0 = TexCoord.xy; }
                #elif defined(FRAGMENT)
                uniform sampler2D Texture;
                varying vec2 TEX0;
                void main() { gl_FragColor = texture2D(Texture, TEX0); }
                #endif
                """.trimIndent(),
                Charsets.UTF_8,
            )
            val glslpFile = File(tmpDir, "dot.glslp")
            glslpFile.writeText(
                """
                shaders = "1"
                shader0 = "dot.glsl"
                filter_linear0 = "true"
                scale_type0 = "viewport"
                """.trimIndent(),
                Charsets.UTF_8,
            )

            val outDir = File(tmpDir, "out")
            val outSlangp = RetroArchGlslToSlangConverter.convertGlslpPreset(
                glslpFile = glslpFile,
                outDir = outDir,
                filterOverride = "nearest",
                scaleOverride = "2x",
            )
            val presetText = outSlangp.readText(Charsets.UTF_8)
            assertTrue(presetText.contains("dot.slang\""))
            assertTrue(presetText.contains("filter_linear0 = \"false\""))
            assertTrue(presetText.contains("scale_type0 = \"source\""))
            assertTrue(presetText.contains("scale0 = \"2.0\""))
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
