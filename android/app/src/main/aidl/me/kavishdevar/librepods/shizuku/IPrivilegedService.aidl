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

package me.kavishdevar.librepods.shizuku;

// Implemented by PrivilegedUserService, which Shizuku runs with the shell identity.
interface IPrivilegedService {
    // Shizuku calls this transaction to stop the process
    void destroy() = 16777114;

    // The process exits as soon as this binder dies, so that it never outlives the app
    void linkToClient(IBinder client) = 1;

    boolean startHeadTracker(String macAddress) = 2;
    // pose: rotation vector then angular velocity (x right, y forward, z up), in HID units
    oneway void sendHeadPose(in int[] pose, int discontinuityCount) = 3;
    void stopHeadTracker() = 4;

    boolean startMicrophone() = 5;
    // 48 kHz, mono, 16-bit
    oneway void writeMicrophone(in byte[] pcm) = 6;
    void stopMicrophone() = 7;

    boolean pressKey(int keyCode) = 8;

    // Uses the poses given to sendHeadPose. Only changes what is heard on this device
    boolean startMediaSpatializer(String macAddress) = 9;
    void stopMediaSpatializer() = 10;
    // see SpatialProfile
    void setSpatialProfile(float headSize, float earNotch, float room) = 11;
    // Applied by the media spatializer. For each band: index of its EqBandType, frequency, gain and q
    void setEqualizer(in float[] bands) = 12;
    // Before starting the media spatializer: false to only apply the equalizer
    void setSpatialized(boolean isSpatialized) = 13;
    // How loud the center, the left and the right of the media spatializer are, from 0 to 1. For what is heard now
    float[] getSoundLevels() = 14;
    // How many channels the apps that are playing media have, 0 when nothing is playing
    int getPlayedChannels() = 15;

    // Also from the background, which apps can't do. The name of an activity, as given by ComponentName
    boolean openActivity(String component) = 16;

    // The apps that are playing media now, which others can't know
    int[] getPlayingUids() = 17;

    // Since the last touch or press of a button, -1 when it's unknown
    long getIdleTimeMs() = 18;
    // Only the apps that are playing
    void pauseMedia() = 19;

    // What the sound is sent in, one of the types of BluetoothCodecConfig. -1 when these headphones don't play anything
    int getMediaCodec(String macAddress) = 20;
    boolean setMediaCodec(String macAddress, int type) = 21;
}
