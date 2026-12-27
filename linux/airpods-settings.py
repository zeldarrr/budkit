#!/usr/bin/env python3
"""Reads and changes the AirPods settings that need an Apple device. They stay in the AirPods, so they still apply once
these are back on your phone. Only needs Python, and apple-identity.sh to be turned on.

  airpods-settings.py status
  airpods-settings.py loud-sound-reduction on|off
  airpods-settings.py transparency off
  airpods-settings.py transparency on [--amplification -1..1] [--balance -1..1] [--tone -1..1]
                                      [--ambient-noise-reduction 0..1] [--conversation-boost on|off]
"""
import argparse
import re
import socket
import struct
import subprocess
import sys
import time

PSM_ATT = 31
TRANSPARENCY, LOUD_SOUND_REDUCTION = 0x18, 0x1B

# indices of the floats: enabled, then for each side 8 for the equalizer and these
LEFT, RIGHT = 9, 21
AMPLIFICATION, TONE, CONVERSATION_BOOST, AMBIENT_NOISE_REDUCTION = range(4)


def find_airpods():
    devices = subprocess.run(["bluetoothctl", "devices", "Paired"], capture_output=True, text=True).stdout
    for address in re.findall(r"Device (\S+)", devices):
        info = subprocess.run(["bluetoothctl", "info", address], capture_output=True, text=True).stdout
        # made by Apple, and plays audio
        if re.search(r"Modalias: bluetooth:v004C", info) and "Audio Sink" in info:
            return address
    sys.exit("No paired AirPods found, give their address with --address")


class Att:
    def __init__(self, address):
        try:
            self.connect(address)
        except ConnectionRefusedError:
            # BlueZ uses the only channel for these settings while the AirPods are connected for audio
            print("Disconnecting the AirPods from this computer first")
            subprocess.run(["bluetoothctl", "disconnect", address], capture_output=True, timeout=15)
            time.sleep(3)
            self.connect(address)

    def connect(self, address):
        self.socket = socket.socket(socket.AF_BLUETOOTH, socket.SOCK_SEQPACKET, socket.BTPROTO_L2CAP)
        self.socket.settimeout(10)
        self.socket.connect((address, PSM_ATT))

    def request(self, data, expected):
        self.socket.send(data)
        while True:
            response = self.socket.recv(1024)
            if response[0] == expected:
                return response[1:]
            if response[0] == 0x01:
                sys.exit("The AirPods refused. Turn on the Apple identity with apple-identity.sh, then try again")

    def read(self, handle):
        return self.request(struct.pack("<BH", 0x0A, handle), 0x0B)

    def write(self, handle, value):
        self.request(struct.pack("<BH", 0x12, handle) + value, 0x13)
        # they acknowledge changes that they ignore, and sometimes return the old value for a moment
        for _ in range(10):
            if self.read(handle) == value:
                return
            time.sleep(0.1)
        sys.exit("The AirPods ignored the change. Turn on the Apple identity with apple-identity.sh, then try again")


def number(low, high):
    def parse(text):
        value = float(text)
        if not low <= value <= high:
            raise argparse.ArgumentTypeError(f"must be between {low} and {high}")
        return value
    return parse


def show(att):
    print("Loud Sound Reduction:", "on" if att.read(LOUD_SOUND_REDUCTION) == b"\1" else "off")
    values = struct.unpack("<26f", att.read(TRANSPARENCY))
    print("Custom transparency:", "on" if values[0] > 0.5 else "off")
    for name, side in ("left", LEFT), ("right", RIGHT):
        print(f"  {name}: amplification {values[side + AMPLIFICATION]:.2f}, tone {values[side + TONE]:.2f}, "
              f"ambient noise reduction {values[side + AMBIENT_NOISE_REDUCTION]:.2f}, "
              f"conversation boost {'on' if values[side + CONVERSATION_BOOST] > 0.5 else 'off'}")


def set_transparency(att, args):
    values = list(struct.unpack("<26f", att.read(TRANSPARENCY)))
    values[0] = float(args.state == "on")
    if args.amplification is not None or args.balance is not None:
        amplification, balance = args.amplification or 0, args.balance or 0
        # the balance lowers the opposite side
        values[LEFT + AMPLIFICATION] = max(-1.0, amplification - max(0, balance))
        values[RIGHT + AMPLIFICATION] = max(-1.0, amplification + min(0, balance))
    for side in LEFT, RIGHT:
        if args.tone is not None:
            values[side + TONE] = args.tone
        if args.ambient_noise_reduction is not None:
            values[side + AMBIENT_NOISE_REDUCTION] = args.ambient_noise_reduction
        if args.conversation_boost is not None:
            values[side + CONVERSATION_BOOST] = float(args.conversation_boost == "on")
    att.write(TRANSPARENCY, struct.pack("<26f", *values))


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--address", help="Bluetooth address of the AirPods, found by itself otherwise")
    commands = parser.add_subparsers(dest="command", required=True)
    commands.add_parser("status")
    commands.add_parser("loud-sound-reduction").add_argument("state", choices=["on", "off"])
    transparency = commands.add_parser("transparency")
    transparency.add_argument("state", choices=["on", "off"])
    transparency.add_argument("--amplification", type=number(-1, 1))
    transparency.add_argument("--balance", type=number(-1, 1))
    transparency.add_argument("--tone", type=number(-1, 1))
    transparency.add_argument("--ambient-noise-reduction", type=number(0, 1))
    transparency.add_argument("--conversation-boost", choices=["on", "off"])
    args = parser.parse_args()

    try:
        att = Att(args.address or find_airpods())
        if args.command == "loud-sound-reduction":
            att.write(LOUD_SOUND_REDUCTION, bytes([args.state == "on"]))
        elif args.command == "transparency":
            set_transparency(att, args)
        show(att)
    except OSError as error:
        sys.exit(f"Couldn't reach the AirPods ({error}). They must be out of the case, near this computer")


if __name__ == "__main__":
    main()
