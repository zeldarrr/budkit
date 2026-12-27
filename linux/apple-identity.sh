#!/bin/bash
# Makes this computer present itself as an Apple device over Bluetooth, which some AirPods settings need.
# Usage: pkexec bash "$PWD/apple-identity.sh" on|off    (disconnects all Bluetooth devices for a moment)
set -e
CONFIG=/etc/bluetooth/main.conf
LINE='DeviceID = bluetooth:004C:0000:0000'

case "$1" in
    on)
        if grep -q '^DeviceID' "$CONFIG"; then echo "Already set: $(grep '^DeviceID' "$CONFIG")"; exit; fi
        sed -i "0,/^\[General\]/s//[General]\n$LINE/" "$CONFIG"
        ;;
    off)
        if ! grep -qx "$LINE" "$CONFIG"; then echo "It wasn't on"; exit; fi
        sed -i "/^$LINE\$/d" "$CONFIG"
        ;;
    *) echo "Usage: $0 on|off"; exit 2 ;;
esac
systemctl restart bluetooth
echo "Apple identity: $1"
