package com.cyankstudios.eternalvhs.render

import android.opengl.GLES20
import com.cyankstudios.eternalvhs.effects.EffectStack

/** Effect shader shared by the live camera and the video editor. */
object VhsShader {
    fun setUniforms(location: (String) -> Int, effect: EffectStack, width: Int, height: Int, timeSeconds: Float) {
        fun uniform1f(name: String, value: Float) = GLES20.glUniform1f(location(name), value)
        fun uniform2f(name: String, x: Float, y: Float) = GLES20.glUniform2f(location(name), x, y)
        uniform2f("uResolution", width.toFloat(), height.toFloat())
        uniform1f("uTime", timeSeconds)
        uniform1f("uSaturation", effect.color.saturation)
        uniform1f("uContrast", effect.color.contrast)
        uniform1f("uBrightness", effect.color.brightness)
        uniform1f("uWarmth", effect.color.warmth)
        uniform1f("uTint", effect.color.tint)
        uniform1f("uChroma", effect.signal.chromaBleed.coerceIn(0f, 1f))
        uniform1f("uChromaPixels", effect.signal.chromaDelayPixels.coerceIn(0f, 5f))
        uniform1f("uNoise", maxOf(effect.signal.lumaNoise, effect.film.grain).coerceIn(0f, 1f))
        uniform1f("uChromaNoise", effect.signal.chromaNoise.coerceIn(0f, 1f))
        uniform1f("uHeadSwitch", effect.tape.headSwitchNoise.coerceIn(0f, 1f))
        uniform1f("uDropout", effect.tape.dropout.coerceIn(0f, 1f))
        uniform1f("uScan", effect.signal.scanlineStrength.coerceIn(0f, 1f))
        uniform1f("uJitter", effect.tape.verticalJitter.coerceIn(0f, 1f))
        uniform1f("uWobble", effect.tape.horizontalWobble.coerceIn(0f, 1f))
        uniform1f("uTracking", effect.tape.trackingBandStrength.coerceIn(0f, 1f))
        uniform1f("uVignette", effect.film.vignette.coerceIn(0f, 1f))
        uniform1f("uHalation", effect.film.halation.coerceIn(0f, 1f))
        uniform1f("uLeak", effect.film.lightLeak.coerceIn(0f, 1f))
        uniform1f("uDust", effect.film.dust.coerceIn(0f, 1f))
        uniform1f("uGateWeave", effect.film.gateWeave.coerceIn(0f, 1f))
        uniform1f("uInterlace", effect.signal.interlaceBlend.coerceIn(0f, 1f))
        uniform1f("uDotCrawl", effect.signal.dotCrawl.coerceIn(0f, 1f))
        uniform1f("uBarrel", effect.lens.barrelDistortion.coerceIn(0f, 1f))
        uniform1f("uAberration", effect.lens.chromaticAberration.coerceIn(0f, 1f))
        uniform1f("uEdgeSoftness", effect.lens.edgeSoftness.coerceIn(0f, 1f))
        uniform1f("uBlock", effect.temporal.blockDisplacement.coerceIn(0f, 1f))
        uniform1f("uEcho", effect.temporal.frameEcho.coerceIn(0f, 1f))
        uniform1f("uColorTrail", effect.temporal.colorTrail.coerceIn(0f, 1f))
    }

        const val FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            #ifdef GL_FRAGMENT_PRECISION_HIGH
            precision highp float;
            #else
            precision mediump float;
            #endif
            uniform samplerExternalOES uTexture;
            uniform sampler2D uHistory;
            uniform sampler2D uOverlay;
            uniform float uOverlayEnabled;
            uniform sampler2D uLut;
            uniform float uLutSize;
            uniform vec3 uLutDomainMin;
            uniform vec3 uLutDomainMax;
            uniform vec2 uResolution;
            uniform float uTime;
            uniform float uSaturation;
            uniform float uContrast;
            uniform float uBrightness;
            uniform float uWarmth;
            uniform float uTint;
            uniform float uChroma;
            uniform float uChromaPixels;
            uniform float uNoise;
            uniform float uScan;
            uniform float uJitter;
            uniform float uWobble;
            uniform float uTracking;
            uniform float uVignette;
            uniform float uHalation;
            uniform float uLeak;
            uniform float uDust;
            uniform float uGateWeave;
            uniform float uInterlace;
            uniform float uDotCrawl;
            uniform float uBarrel;
            uniform float uAberration;
            uniform float uEdgeSoftness;
            uniform float uBlock;
            uniform float uEcho;
            uniform float uColorTrail;
            uniform float uHistoryValid;
            uniform float uChromaNoise;
            uniform float uHeadSwitch;
            uniform float uDropout;
            varying vec2 vTexCoord;
            vec3 sampleLut(vec3 color) {
                if (uLutSize < 2.0) return color;
                vec3 span = max(uLutDomainMax - uLutDomainMin, vec3(0.00001));
                vec3 coord = clamp((color - uLutDomainMin) / span, 0.0, 1.0) * (uLutSize - 1.0);
                float blue0 = floor(coord.b);
                float blue1 = min(blue0 + 1.0, uLutSize - 1.0);
                float blueMix = fract(coord.b);
                float atlasWidth = uLutSize * uLutSize;
                vec2 rg = (coord.rg + vec2(0.5)) / uLutSize;
                vec2 uv0 = vec2((blue0 * uLutSize + coord.r + 0.5) / atlasWidth, rg.y);
                vec2 uv1 = vec2((blue1 * uLutSize + coord.r + 0.5) / atlasWidth, rg.y);
                return mix(texture2D(uLut, uv0).rgb, texture2D(uLut, uv1).rgb, blueMix);
            }
            float hash(vec2 p) {
                return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
            }
            void main() {
                vec2 centered = vTexCoord - 0.5;
                float radius2 = dot(centered, centered);
                vec2 uv = vTexCoord + centered * radius2 * uBarrel * 0.32;
                float rowWave = sin(uv.y * 91.0 + uTime * 2.2);
                uv.x += rowWave * uWobble * 0.0025;
                uv.x += sin(uTime * 1.7) * uGateWeave * 0.0018;
                uv.y += sin(uTime * 3.1) * (uJitter + uGateWeave) * 0.0018;
                float blockLine = floor(uv.y * 18.0);
                float blockShift = (hash(vec2(blockLine, floor(uTime * 4.0))) - 0.5) * uBlock * 0.012;
                uv.x += blockShift;
                // Screen space, so tape damage stays put regardless of sensor rotation.
                vec2 screen = gl_FragCoord.xy / max(uResolution, vec2(1.0));
                float tick = mod(floor(uTime * 24.0), 97.0);
                float headZone = (1.0 - smoothstep(0.02, 0.055, screen.y)) * step(0.001, uHeadSwitch);
                float headLine = hash(vec2(floor(screen.y * 240.0), tick));
                uv.x += (headLine - 0.5) * headZone * uHeadSwitch * 0.08;
                vec4 base = texture2D(uTexture, uv);
                vec2 chromaUv = uv + vec2(uChromaPixels / max(uResolution.x, 1.0), 0.0);
                vec2 redUv = uv + centered * uAberration * 0.012;
                vec2 blueUv = uv - centered * uAberration * 0.012;
                vec3 shifted = texture2D(uTexture, chromaUv).rgb;
                base.rgb = mix(base.rgb, vec3(shifted.r, base.g, shifted.b), uChroma * 0.48);
                base.r = mix(base.r, texture2D(uTexture, redUv).r, uAberration);
                base.b = mix(base.b, texture2D(uTexture, blueUv).b, uAberration);
                float luma = dot(base.rgb, vec3(0.299, 0.587, 0.114));
                base.rgb = mix(vec3(luma), base.rgb, uSaturation);
                base.rgb = (base.rgb - 0.5) * uContrast + 0.5 + uBrightness;
                base.r += uWarmth * 0.12;
                base.b -= uWarmth * 0.10;
                base.g += uTint * 0.22;
                base.r *= 1.0 - uTint * 0.30;
                base.b *= 1.0 - uTint * 0.55;
                float scan = 1.0 - uScan * (0.10 + 0.12 * (0.5 + 0.5 * sin(gl_FragCoord.y * 3.14159)));
                float interlace = mod(floor(gl_FragCoord.y), 2.0);
                scan *= 1.0 - interlace * uInterlace * 0.10;
                base.rgb *= scan;
                float trackingLine = step(0.985, fract(uv.y * 7.0 + uTime * 0.13));
                base.rgb *= 1.0 - trackingLine * uTracking * 0.55;
                float noise = (hash(gl_FragCoord.xy + floor(uTime * 24.0)) - 0.5) * uNoise * 0.18;
                noise += (hash(vec2(floor(gl_FragCoord.x / 3.0), floor(gl_FragCoord.y / 3.0))) - 0.5) * uDotCrawl * 0.08;
                base.rgb += noise;
                vec2 cell = floor(screen * vec2(120.0, 160.0));
                vec3 chroma = vec3(hash(cell + tick), 0.5, hash(cell + tick + 19.0)) - 0.5;
                chroma.g = -(chroma.r + chroma.b) * 0.35;
                base.rgb += chroma * uChromaNoise * 0.22;
                float speck = hash(floor(screen * vec2(320.0, 240.0)) + tick);
                base.rgb = mix(base.rgb, vec3(speck), headZone * uHeadSwitch * step(0.45, headLine));
                float row = floor(screen.y * 240.0);
                float start = hash(vec2(row, tick + 7.0));
                float inRun = step(start, screen.x) * step(screen.x, start + 0.12);
                float lost = step(1.0 - uDropout * 0.012, hash(vec2(row, tick + 31.0))) * inRun;
                base.rgb = mix(base.rgb, vec3(0.65 + 0.35 * speck), lost);
                float lumaPeak = max(max(base.r, base.g), base.b);
                base.rgb += max(lumaPeak - 0.78, 0.0) * uHalation * vec3(0.30, 0.13, 0.04);
                float leak = max(0.0, 1.0 - length((uv - vec2(0.08, 0.88)) * vec2(1.0, 1.3)) * 1.8);
                base.rgb += leak * uLeak * vec3(0.24, 0.10, 0.025);
                float dust = step(0.997, hash(floor(gl_FragCoord.xy / 2.0) + floor(uTime * 8.0)));
                base.rgb += dust * uDust * 0.75;
                float vignette = 1.0 - smoothstep(0.18, 0.82, length(centered));
                base.rgb *= mix(1.0, vignette, uVignette * 0.65);
                float edge = smoothstep(0.35, 0.78, length(centered));
                base.rgb = mix(base.rgb, vec3(dot(base.rgb, vec3(0.299, 0.587, 0.114))), edge * uEdgeSoftness * 0.25);
                base.rgb = sampleLut(clamp(base.rgb, 0.0, 1.0));
                if (uHistoryValid > 0.5) {
                    vec2 screenUv = gl_FragCoord.xy / max(uResolution, vec2(1.0));
                    vec3 previous = texture2D(uHistory, screenUv).rgb;
                    base.rgb = mix(base.rgb, previous, uEcho * 0.62);
                    base.rgb = mix(base.rgb, vec3(previous.r, base.g, previous.b), uColorTrail * 0.34);
                }
                if (uOverlayEnabled > 0.5) {
                    vec4 overlay = texture2D(uOverlay, vec2(screen.x, 1.0 - screen.y));
                    base.rgb = base.rgb * (1.0 - overlay.a) + overlay.rgb;
                }
                gl_FragColor = vec4(clamp(base.rgb, 0.0, 1.0), base.a);
            }
        """
}
