// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Runtime.InteropServices;
using StormSaturn.Core.Native;

namespace StormSaturn.Core.Input;

/// <summary>
/// XInput gamepad reader mapping Xbox / 8BitDo M30 / XInput controllers (ports 0..1)
/// to Sega Saturn 6-Button Pad (A/B/C/X/Y/Z/L/R/Start) and 3D Control Pad (analog stick + L/R triggers).
/// </summary>
public sealed unsafe class XInputGamepadService
{
    private const int Deadzone = 7849;

    private const ushort XINPUT_GAMEPAD_DPAD_UP = 0x0001;
    private const ushort XINPUT_GAMEPAD_DPAD_DOWN = 0x0002;
    private const ushort XINPUT_GAMEPAD_DPAD_LEFT = 0x0004;
    private const ushort XINPUT_GAMEPAD_DPAD_RIGHT = 0x0008;
    private const ushort XINPUT_GAMEPAD_START = 0x0010;
    private const ushort XINPUT_GAMEPAD_BACK = 0x0020;
    private const ushort XINPUT_GAMEPAD_LEFT_SHOULDER = 0x0100;
    private const ushort XINPUT_GAMEPAD_RIGHT_SHOULDER = 0x0200;
    private const ushort XINPUT_GAMEPAD_A = 0x1000;
    private const ushort XINPUT_GAMEPAD_B = 0x2000;
    private const ushort XINPUT_GAMEPAD_X = 0x4000;
    private const ushort XINPUT_GAMEPAD_Y = 0x8000;

    [StructLayout(LayoutKind.Sequential)]
    private struct XINPUT_GAMEPAD
    {
        public ushort wButtons;
        public byte bLeftTrigger;
        public byte bRightTrigger;
        public short sThumbLX;
        public short sThumbLY;
        public short sThumbRX;
        public short sThumbRY;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct XINPUT_STATE
    {
        public uint dwPacketNumber;
        public XINPUT_GAMEPAD Gamepad;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct XINPUT_VIBRATION
    {
        public ushort wLeftMotorSpeed;
        public ushort wRightMotorSpeed;
    }

    private readonly delegate* unmanaged[Stdcall]<uint, XINPUT_STATE*, uint> _xInputGetState;
    private readonly delegate* unmanaged[Stdcall]<uint, XINPUT_VIBRATION*, uint> _xInputSetState;

    public bool IsSupported => _xInputGetState != null;
    public bool IsConnected { get; private set; }
    public bool IsPort2Connected { get; private set; }

    public XInputGamepadService()
    {
        if (!OperatingSystem.IsWindows()) return;

        if (!NativeLibrary.TryLoad("xinput1_4.dll", out nint lib) &&
            !NativeLibrary.TryLoad("xinput9_1_0.dll", out lib) &&
            !NativeLibrary.TryLoad("xinput1_3.dll", out lib))
        {
            return;
        }

        if (NativeLibrary.TryGetExport(lib, "XInputGetState", out nint getProc))
        {
            _xInputGetState = (delegate* unmanaged[Stdcall]<uint, XINPUT_STATE*, uint>)getProc;
        }

        if (NativeLibrary.TryGetExport(lib, "XInputSetState", out nint setProc))
        {
            _xInputSetState = (delegate* unmanaged[Stdcall]<uint, XINPUT_VIBRATION*, uint>)setProc;
        }
    }

    public uint PollSaturnPad(
        int playerIndex,
        SaturnPadType padType,
        out short analogX,
        out short analogY,
        out ushort lTrig,
        out ushort rTrig,
        out bool fastForwardHeld)
    {
        analogX = 0;
        analogY = 0;
        lTrig = 0;
        rTrig = 0;
        fastForwardHeld = false;

        if (_xInputGetState == null || playerIndex < 0 || playerIndex > 3)
        {
            if (playerIndex == 0) IsConnected = false;
            else if (playerIndex == 1) IsPort2Connected = false;
            return 0;
        }

        XINPUT_STATE state = default;
        if (_xInputGetState((uint)playerIndex, &state) != 0)
        {
            if (playerIndex == 0) IsConnected = false;
            else if (playerIndex == 1) IsPort2Connected = false;
            return 0;
        }

        if (playerIndex == 0) IsConnected = true;
        else if (playerIndex == 1) IsPort2Connected = true;

        ushort b = state.Gamepad.wButtons;
        uint mask = 0;

        // Sega Saturn 6-Button + 8BitDo M30 / Xbox hybrid mapping:
        // Face buttons: Xbox A -> Saturn A, Xbox B -> Saturn B, Xbox X -> Saturn X, Xbox Y -> Saturn Y
        // Upper/Rightmost Saturn buttons C & Z: Xbox RB -> Saturn C, Xbox LB -> Saturn Z (or L/R on triggers!)
        // Triggers: LT -> Saturn L (plus analog L trigger), RT -> Saturn R (plus analog R trigger)
        if ((b & XINPUT_GAMEPAD_A) != 0) mask |= (uint)SaturnKeyMask.A;
        if ((b & XINPUT_GAMEPAD_B) != 0) mask |= (uint)SaturnKeyMask.B;
        if ((b & XINPUT_GAMEPAD_RIGHT_SHOULDER) != 0) mask |= (uint)SaturnKeyMask.C;
        if ((b & XINPUT_GAMEPAD_X) != 0) mask |= (uint)SaturnKeyMask.X;
        if ((b & XINPUT_GAMEPAD_Y) != 0) mask |= (uint)SaturnKeyMask.Y;
        if ((b & XINPUT_GAMEPAD_LEFT_SHOULDER) != 0) mask |= (uint)SaturnKeyMask.Z;
        if ((b & XINPUT_GAMEPAD_START) != 0) mask |= (uint)SaturnKeyMask.Start;
        if ((b & XINPUT_GAMEPAD_BACK) != 0) fastForwardHeld = true;

        if (state.Gamepad.bLeftTrigger > 64) mask |= (uint)SaturnKeyMask.L;
        if (state.Gamepad.bRightTrigger > 64) mask |= (uint)SaturnKeyMask.R;

        if ((b & XINPUT_GAMEPAD_DPAD_UP) != 0) mask |= (uint)SaturnKeyMask.Up;
        if ((b & XINPUT_GAMEPAD_DPAD_DOWN) != 0) mask |= (uint)SaturnKeyMask.Down;
        if ((b & XINPUT_GAMEPAD_DPAD_LEFT) != 0) mask |= (uint)SaturnKeyMask.Left;
        if ((b & XINPUT_GAMEPAD_DPAD_RIGHT) != 0) mask |= (uint)SaturnKeyMask.Right;

        if (padType == SaturnPadType.Analog3D)
        {
            short lx = state.Gamepad.sThumbLX;
            short ly = state.Gamepad.sThumbLY;
            if (Math.Abs((int)lx) < Deadzone) lx = 0;
            if (Math.Abs((int)ly) < Deadzone) ly = 0;
            analogX = lx;
            // Saturn 3D Control Pad Y axis: invert XInput Y (+up -> -up)
            analogY = ly == short.MinValue ? short.MaxValue : (short)-ly;
            lTrig = (ushort)(state.Gamepad.bLeftTrigger * 257);
            rTrig = (ushort)(state.Gamepad.bRightTrigger * 257);
        }
        else
        {
            if (state.Gamepad.sThumbLY > Deadzone) mask |= (uint)SaturnKeyMask.Up;
            if (state.Gamepad.sThumbLY < -Deadzone) mask |= (uint)SaturnKeyMask.Down;
            if (state.Gamepad.sThumbLX < -Deadzone) mask |= (uint)SaturnKeyMask.Left;
            if (state.Gamepad.sThumbLX > Deadzone) mask |= (uint)SaturnKeyMask.Right;
        }

        return mask;
    }

    public void StopRumble(int playerIndex = 0)
    {
        if (_xInputSetState == null) return;
        var vib = new XINPUT_VIBRATION { wLeftMotorSpeed = 0, wRightMotorSpeed = 0 };
        _xInputSetState((uint)playerIndex, &vib);
    }
}
