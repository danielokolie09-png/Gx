package com.example.minecraft.render

import android.graphics.Color
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

class Schematic3DRenderer : GLSurfaceView.Renderer {

    private class GpuChunk(
        val vboId: Int,
        val iboId: Int,
        val indexCount: Int
    )

    private var programId = 0
    private var aPosLoc = 0
    private var aTexLoc = 0
    private var aLocalUvLoc = 0
    private var aShadeLoc = 0
    private var uMvpLoc = 0
    private var uTexLoc = 0
    private var uShowGridLoc = 0

    private var atlasTextureId = 0
    private val gpuChunks = ArrayList<GpuChunk>()

    @Volatile
    private var pendingMesh: VoxelMeshData? = null
    @Volatile
    private var hasPendingMesh = false

    @Volatile
    var showGrid: Boolean = true
    @Volatile
    var bgColorInt: Int = Color.rgb(246, 249, 247)

    // Orbit camera state
    @Volatile
    var yawDeg: Float = 38f
    @Volatile
    var pitchDeg: Float = 34f
    @Volatile
    var zoomFactor: Float = 1.0f
    @Volatile
    var panX: Float = 0f
    @Volatile
    var panY: Float = 0f

    private var boundingRadius: Float = 8f
    private var viewWidth = 1
    private var viewHeight = 1

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val tempMatrix = FloatArray(16)

    fun setMeshData(mesh: VoxelMeshData?) {
        pendingMesh = mesh
        hasPendingMesh = true
        if (mesh != null) {
            val w = mesh.width.toFloat()
            val h = if (mesh.singleLayerOnly) 1f else mesh.height.toFloat()
            val l = mesh.length.toFloat()
            boundingRadius = max(2f, sqrt(w * w + h * h + l * l) * 0.5f)
        }
    }

    fun resetCamera() {
        yawDeg = 38f
        pitchDeg = 34f
        zoomFactor = 1.0f
        panX = 0f
        panY = 0f
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        programId = createProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        aPosLoc = GLES20.glGetAttribLocation(programId, "aPosition")
        aTexLoc = GLES20.glGetAttribLocation(programId, "aTexCoord")
        aLocalUvLoc = GLES20.glGetAttribLocation(programId, "aLocalUv")
        aShadeLoc = GLES20.glGetAttribLocation(programId, "aShade")
        uMvpLoc = GLES20.glGetUniformLocation(programId, "uMvpMatrix")
        uTexLoc = GLES20.glGetUniformLocation(programId, "uTexture")
        uShowGridLoc = GLES20.glGetUniformLocation(programId, "uShowGrid")

        // If surface was recreated after pause, re-upload existing mesh if needed
        if (pendingMesh != null) {
            hasPendingMesh = true
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewWidth = max(1, width)
        viewHeight = max(1, height)
        GLES20.glViewport(0, 0, viewWidth, viewHeight)
        val aspect = viewWidth.toFloat() / viewHeight.toFloat()
        Matrix.perspectiveM(projMatrix, 0, 45f, aspect, 0.2f, 2000f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val bg = bgColorInt
        GLES20.glClearColor(
            Color.red(bg) / 255f,
            Color.green(bg) / 255f,
            Color.blue(bg) / 255f,
            1f
        )
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        if (hasPendingMesh) {
            hasPendingMesh = false
            uploadPendingMeshToGpu()
        }

        if (gpuChunks.isEmpty() || atlasTextureId == 0) return

        // Compute orbit camera position
        val pitchRad = Math.toRadians(pitchDeg.coerceIn(-85f, 85f).toDouble())
        val yawRad = Math.toRadians(yawDeg.toDouble())
        val baseDistance = boundingRadius * 2.25f
        val dist = (baseDistance / zoomFactor.coerceIn(0.25f, 6.0f)).coerceIn(1.5f, 1500f)

        val camX = (dist * cos(pitchRad) * sin(yawRad)).toFloat()
        val camY = (dist * sin(pitchRad)).toFloat()
        val camZ = (dist * cos(pitchRad) * cos(yawRad)).toFloat()

        Matrix.setLookAtM(
            viewMatrix, 0,
            camX, camY, camZ,
            0f, 0f, 0f,
            0f, 1f, 0f
        )

        // Apply screen-space pan in model/view space
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(tempMatrix, 0, viewMatrix, 0, modelMatrix, 0)

        val panScale = dist * 0.0018f
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, panX * panScale, -panY * panScale, 0f)
        val pannedView = FloatArray(16)
        Matrix.multiplyMM(pannedView, 0, modelMatrix, 0, tempMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, projMatrix, 0, pannedView, 0)

        GLES20.glUseProgram(programId)
        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
        GLES20.glUniform1f(uShowGridLoc, if (showGrid) 1.0f else 0.0f)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, atlasTextureId)
        GLES20.glUniform1i(uTexLoc, 0)

        val strideBytes = VoxelMeshBuilder.FLOATS_PER_VERTEX * 4
        for (chunk in gpuChunks) {
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, chunk.vboId)
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, chunk.iboId)

            GLES20.glEnableVertexAttribArray(aPosLoc)
            GLES20.glVertexAttribPointer(aPosLoc, 3, GLES20.GL_FLOAT, false, strideBytes, 0)

            GLES20.glEnableVertexAttribArray(aTexLoc)
            GLES20.glVertexAttribPointer(aTexLoc, 2, GLES20.GL_FLOAT, false, strideBytes, 3 * 4)

            GLES20.glEnableVertexAttribArray(aLocalUvLoc)
            GLES20.glVertexAttribPointer(aLocalUvLoc, 2, GLES20.GL_FLOAT, false, strideBytes, 5 * 4)

            GLES20.glEnableVertexAttribArray(aShadeLoc)
            GLES20.glVertexAttribPointer(aShadeLoc, 1, GLES20.GL_FLOAT, false, strideBytes, 7 * 4)

            GLES20.glDrawElements(GLES20.GL_TRIANGLES, chunk.indexCount, GLES20.GL_UNSIGNED_SHORT, 0)
        }

        GLES20.glDisableVertexAttribArray(aPosLoc)
        GLES20.glDisableVertexAttribArray(aTexLoc)
        GLES20.glDisableVertexAttribArray(aLocalUvLoc)
        GLES20.glDisableVertexAttribArray(aShadeLoc)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    private fun uploadPendingMeshToGpu() {
        clearGpuBuffers()
        val mesh = pendingMesh ?: return
        if (mesh.chunks.isEmpty()) return

        // Upload atlas texture
        val texIds = IntArray(1)
        GLES20.glGenTextures(1, texIds, 0)
        atlasTextureId = texIds[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, atlasTextureId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, mesh.atlasBitmap, 0)

        // Upload VBO + IBO per chunk
        for (chunk in mesh.chunks) {
            val bufs = IntArray(2)
            GLES20.glGenBuffers(2, bufs, 0)
            val vbo = bufs[0]
            val ibo = bufs[1]

            val vBuf: FloatBuffer = chunk.vertexBuffer
            vBuf.position(0)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo)
            GLES20.glBufferData(
                GLES20.GL_ARRAY_BUFFER,
                vBuf.capacity() * 4,
                vBuf,
                GLES20.GL_STATIC_DRAW
            )

            val iBuf: ShortBuffer = chunk.indexBuffer
            iBuf.position(0)
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, ibo)
            GLES20.glBufferData(
                GLES20.GL_ELEMENT_ARRAY_BUFFER,
                chunk.indexCount * 2,
                iBuf,
                GLES20.GL_STATIC_DRAW
            )

            gpuChunks.add(GpuChunk(vbo, ibo, chunk.indexCount))
        }
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    private fun clearGpuBuffers() {
        if (gpuChunks.isNotEmpty()) {
            val ids = IntArray(gpuChunks.size * 2)
            var idx = 0
            for (c in gpuChunks) {
                ids[idx++] = c.vboId
                ids[idx++] = c.iboId
            }
            GLES20.glDeleteBuffers(ids.size, ids, 0)
            gpuChunks.clear()
        }
        if (atlasTextureId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(atlasTextureId), 0)
            atlasTextureId = 0
        }
    }

    private fun createProgram(vertexSrc: String, fragmentSrc: String): Int {
        val vShader = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vShader)
        GLES20.glAttachShader(program, fShader)
        GLES20.glLinkProgram(program)
        return program
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        return shader
    }

    companion object {
        private const val VERTEX_SHADER = """
            uniform mat4 uMvpMatrix;
            attribute vec3 aPosition;
            attribute vec2 aTexCoord;
            attribute vec2 aLocalUv;
            attribute float aShade;
            varying vec2 vTexCoord;
            varying vec2 vLocalUv;
            varying float vShade;
            void main() {
                gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
                vTexCoord = aTexCoord;
                vLocalUv = aLocalUv;
                vShade = aShade;
            }
        """

        private const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTexture;
            uniform float uShowGrid;
            varying vec2 vTexCoord;
            varying vec2 vLocalUv;
            varying float vShade;
            void main() {
                vec4 tex = texture2D(uTexture, vTexCoord);
                if (tex.a < 0.1) discard;
                vec3 rgb = tex.rgb * vShade;
                if (uShowGrid > 0.5) {
                    if (vLocalUv.x < 0.04 || vLocalUv.x > 0.96 || vLocalUv.y < 0.04 || vLocalUv.y > 0.96) {
                        rgb = mix(rgb, vec3(0.08, 0.14, 0.10), 0.42);
                    }
                }
                gl_FragColor = vec4(rgb, tex.a);
            }
        """
    }
}
