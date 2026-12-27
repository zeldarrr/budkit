/*
    LibrePods - AirPods liberated from Apple’s ecosystem
    Copyright (C) 2025 LibrePods contributors

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>.
*/

package me.kavishdevar.librepods.shizuku

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.util.Log

private const val TAG = "LoopbackPolicy"

/**
 * Takes the place of what other apps play or record, using Android's hidden AudioPolicy. Needs MODIFY_AUDIO_ROUTING.
 * Android drops it by itself if this process dies.
 *
 * @param role name of a constant of AudioMixingRule: MIX_ROLE_INJECTOR for microphones, MIX_ROLE_PLAYERS for playback
 */
@SuppressLint("PrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi", "BlockedPrivateApi")
internal class LoopbackPolicy(format: AudioFormat, role: String, addRules: Rules.() -> Unit) : AutoCloseable {
    class Rules(private val ruleClass: Class<*>, private val builder: Any) {
        fun match(rule: String, value: Any) = add("addMixRule", rule, value)

        fun exclude(rule: String, value: Any) = add("excludeMixRule", rule, value)

        private fun add(method: String, rule: String, value: Any) {
            builder.javaClass.getMethod(method, Int::class.java, Any::class.java)
                .invoke(builder, ruleClass.getField(rule).getInt(null), value)
        }
    }

    private val mix: Any
    private val policy: Any

    init {
        ShellIdentity.assume()
        mix = createMix(format, role, addRules)
        policy = createPolicy(mix)

        val result = AudioManager::class.java
            .getDeclaredMethod("registerAudioPolicyStatic", policy.javaClass)
            .apply { isAccessible = true }
            .invoke(null, policy) as Int
        check(result == 0) { "registerAudioPolicy returned $result" }
    }

    /** What is written to it is what other apps record. */
    fun createTrack() =
        policy.javaClass.getMethod("createAudioTrackSource", mix.javaClass).invoke(policy, mix) as AudioTrack

    /** Records what other apps play. */
    fun createRecord() =
        policy.javaClass.getMethod("createAudioRecordSink", mix.javaClass).invoke(policy, mix) as AudioRecord

    override fun close() {
        try {
            AudioManager::class.java
                .getDeclaredMethod("unregisterAudioPolicyAsyncStatic", policy.javaClass)
                .apply { isAccessible = true }
                .invoke(null, policy)
        } catch (e: ReflectiveOperationException) {
            Log.e(TAG, "couldn't unregister the audio policy", e)
        }
    }

    private fun createMix(format: AudioFormat, role: String, addRules: Rules.() -> Unit): Any {
        val ruleClass = Class.forName("android.media.audiopolicy.AudioMixingRule")
        val ruleBuilderClass = Class.forName("android.media.audiopolicy.AudioMixingRule\$Builder")
        val ruleBuilder = ruleBuilderClass.getConstructor().newInstance()
        ruleBuilderClass.getMethod("setTargetMixRole", Int::class.java)
            .invoke(ruleBuilder, ruleClass.getField(role).getInt(null))
        Rules(ruleClass, ruleBuilder).addRules()

        val mixClass = Class.forName("android.media.audiopolicy.AudioMix")
        val mixBuilderClass = Class.forName("android.media.audiopolicy.AudioMix\$Builder")
        val mixBuilder = mixBuilderClass.getConstructor(ruleClass)
            .newInstance(ruleBuilderClass.getMethod("build").invoke(ruleBuilder))
        mixBuilderClass.getMethod("setFormat", AudioFormat::class.java).invoke(mixBuilder, format)
        mixBuilderClass.getMethod("setRouteFlags", Int::class.java)
            .invoke(mixBuilder, mixClass.getField("ROUTE_FLAG_LOOP_BACK").getInt(null))
        return mixBuilderClass.getMethod("build").invoke(mixBuilder)!!
    }

    private fun createPolicy(mix: Any): Any {
        val builderClass = Class.forName("android.media.audiopolicy.AudioPolicy\$Builder")
        val builder = builderClass.getConstructor(Context::class.java).newInstance(ShellIdentity.context)
        builderClass.getMethod("addMix", mix.javaClass).invoke(builder, mix)
        return builderClass.getMethod("build").invoke(builder)!!
    }
}
