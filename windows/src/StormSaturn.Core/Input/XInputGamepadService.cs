// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Runtime.InteropServices;
using StormSaturn.Core.Native;

namespace StormSaturn.Core.Input;

/// <summary>
/// Full raw snapshot of an XInput controller (buttons, triggers, and both analog sticks)
/// with hysteresis-aware hotkey token matching and capture detection.
/// </summary>
public readonly record struct XInputRawState(
    bool Connected,
    ushort Buttons,
    byte LeftTrigger,
    byte RightTrigger,
    short ThumbLX,
    short ThumbLY,
    short ThumbRX,
    short ThumbRY)
{
    public const ushort ButtonDpadUp = 0x0001;
    public const ushort ButtonDpadDown = 0x0002;
    public const ushort ButtonDpadLeft = 0x0004;
    public const ushort ButtonDpadRight = 0x0008;
    public const ushort ButtonStart = 0x0010;
    public const ushort ButtonBack = 0x0020;
    public const ushort ButtonLeftThumb = 0x0040;
    public const ushort ButtonRightThumb = 0x0080;
    public const ushort ButtonLeftShoulder = 0x0100;
    public const ushort ButtonRightShoulder = 0x0200;
    public const ushort ButtonA = 0x1000;
    public const ushort ButtonB = 0x2000;
    public const ushort ButtonX = 0x4000;
    public const ushort ButtonY = 0x8000;

    // 0.45f press / 0.30f release hysteresis thresholds
    public const short StickPressThreshold = 14745;
    public const short StickReleaseThreshold = 9830;
    public const byte TriggerPressThreshold = 115;
    public const byte TriggerReleaseThreshold = 76;

    public static readonly string[] AllSupportedTokens =
    [
        "A", "B", "X", "Y",
        "LB", "RB", "L3", "R3",
        "BACK", "START",
        "DPAD_UP", "DPAD_DOWN", "DPAD_LEFT", "DPAD_RIGHT",
        "LT", "RT",
        "RS_RIGHT", "RS_LEFT", "RS_UP", "RS_DOWN",
        "LS_RIGHT", "LS_LEFT", "LS_UP", "LS_DOWN",
    ];

    public bool IsTokenActive(string? token, bool wasActive = false)
    {
        if (!Connected || string.IsNullOrWhiteSpace(token)) return false;
        short stickThresh = wasActive ? StickReleaseThreshold : StickPressThreshold;
        byte trigThresh = wasActive ? TriggerReleaseThreshold : TriggerPressThreshold;

        return token.Trim().ToUpperInvariant() switch
        {
            "A" => (Buttons & ButtonA) != 0,
            "B" => (Buttons & ButtonB) != 0,
            "X" => (Buttons & ButtonX) != 0,
            "Y" => (Buttons & ButtonY) != 0,
            "LB" or "L1" => (Buttons & ButtonLeftShoulder) != 0,
            "RB" or "R1" => (Buttons & ButtonRightShoulder) != 0,
            "L3" or "THUMBL" => (Buttons & ButtonLeftThumb) != 0,
            "R3" or "THUMBR" => (Buttons & ButtonRightThumb) != 0,
            "BACK" or "SELECT" => (Buttons & ButtonBack) != 0,
            "START" => (Buttons & ButtonStart) != 0,
            "DPAD_UP" => (Buttons & ButtonDpadUp) != 0,
            "DPAD_DOWN" => (Buttons & ButtonDpadDown) != 0,
            "DPAD_LEFT" => (Buttons & ButtonDpadLeft) != 0,
            "DPAD_RIGHT" => (Buttons & ButtonDpadRight) != 0,
            "LT" or "L2" => LeftTrigger >= trigThresh,
            "RT" or "R2" => RightTrigger >= trigThresh,
            "RS_RIGHT" => ThumbRX >= stickThresh,
            "RS_LEFT" => ThumbRX <= -stickThresh,
            "RS_UP" => ThumbRY >= stickThresh,
            "RS_DOWN" => ThumbRY <= -stickThresh,
            "LS_RIGHT" => ThumbLX >= stickThresh,
            "LS_LEFT" => ThumbLX <= -stickThresh,
            "LS_UP" => ThumbLY >= stickThresh,
            "LS_DOWN" => ThumbLY <= -stickThresh,
            _ => false,
        };
    }

    public HashSet<string> GetActiveTokens()
    {
        var active = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        if (!Connected) return active;
        foreach (string token in AllSupportedTokens)
        {
            if (IsTokenActive(token, wasActive: false))
            {
                active.Add(token);
            }
        }
        return active;
    }

    public string? DetectFirstNewToken(IReadOnlySet<string>? baselineActive = null)
    {
        if (!Connected) return null;
        foreach (string token in AllSupportedTokens)
        {
            if (IsTokenActive(token, wasActive: false) &&
                (baselineActive == null || !baselineActive.Contains(token)))
            {
                return token;
            }
        }
        return null;
    }
}

/// <summary>
/// XInput gamepad reader mapping Xbox / 8BitDo M30 / XInput controllers (ports 0..1)
/// to Sega Saturn 6-Button Pad (A/B/C/X/Y/Z/L/R/Start) and 3D Control Pad (analog stick + L/R triggers),
/// while exposing full raw state for configurable gamepad hotkeys.
/// </summary>
public sealed unsafe class XInputGamepadService
{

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

    private bool TryGetState(int playerIndex, out XINPUT_STATE state)
    {
        state = default;
        if (_xInputGetState == null || playerIndex < 0 || playerIndex > 3)
        {
            UpdateConnectionFlag(playerIndex, false);
            return false;
        }

        XINPUT_STATE tmp = default;
        if (_xInputGetState((uint)playerIndex, &tmp) != 0)
        {
            UpdateConnectionFlag(playerIndex, false);
            return false;
        }

        UpdateConnectionFlag(playerIndex, true);
        state = tmp;
        return true;
    }

    private void UpdateConnectionFlag(int playerIndex, bool connected)
    {
        if (playerIndex == 0) IsConnected = connected;
        else if (playerIndex == 1) IsPort2Connected = connected;
    }

    public XInputRawState PollRawState(int playerIndex = 0)
    {
        if (!TryGetState(playerIndex, out XINPUT_STATE state))
        {
            return default;
        }

        return new XInputRawState(
            Connected: true,
            Buttons: state.Gamepad.wButtons,
            LeftTrigger: state.Gamepad.bLeftTrigger,
            RightTrigger: state.Gamepad.bRightTrigger,
            ThumbLX: state.Gamepad.sThumbLX,
            ThumbLY: state.Gamepad.sThumbLY,
            ThumbRX: state.Gamepad.sThumbRX,
            ThumbRY: state.Gamepad.sThumbRY);
    }

    public uint PollSaturnPad(
        int playerIndex,
        SaturnPadType padType,
        out short analogX,
        out short analogY,
        out ushort lTrig,
        out ushort rTrig,
        out bool fastForwardHeld,
        int deadzonePct = 15)
    {
        XInputRawState raw = PollRawState(playerIndex);
        fastForwardHeld = false;
        return MapRawToSaturnPad(raw, padType, out analogX, out analogY, out lTrig, out rTrig, deadzonePct);
    }

    public static short DeadzoneFromPct(int deadzonePct) =>
        (short)Math.Clamp((int)Math.Round(32767.0 * Math.Clamp(deadzonePct, 5, 40) / 100.0), 1600, 14000);

    public static uint MapRawToSaturnPad(
        in XInputRawState raw,
        SaturnPadType padType,
        out short analogX,
        out short analogY,
        out ushort lTrig,
        out ushort rTrig,
        int deadzonePct = 15)
    {
        analogX = 0;
        analogY = 0;
        lTrig = 0;
        rTrig = 0;
        if (!raw.Connected) return 0;

        ushort b = raw.Buttons;
        uint mask = 0;
        short deadzone = DeadzoneFromPct(deadzonePct);

        if ((b & XInputRawState.ButtonA) != 0) mask |= (uint)SaturnKeyMask.A;
        if ((b & XInputRawState.ButtonB) != 0) mask |= (uint)SaturnKeyMask.B;
        if ((b & XInputRawState.ButtonRightShoulder) != 0) mask |= (uint)SaturnKeyMask.C;
        if ((b & XInputRawState.ButtonX) != 0) mask |= (uint)SaturnKeyMask.X;
        if ((b & XInputRawState.ButtonY) != 0) mask |= (uint)SaturnKeyMask.Y;
        if ((b & XInputRawState.ButtonLeftShoulder) != 0) mask |= (uint)SaturnKeyMask.Z;
        if ((b & XInputRawState.ButtonStart) != 0) mask |= (uint)SaturnKeyMask.Start;

        if (raw.LeftTrigger > 64) mask |= (uint)SaturnKeyMask.L;
        if (raw.RightTrigger > 64) mask |= (uint)SaturnKeyMask.R;

        if ((b & XInputRawState.ButtonDpadUp) != 0) mask |= (uint)SaturnKeyMask.Up;
        if ((b & XInputRawState.ButtonDpadDown) != 0) mask |= (uint)SaturnKeyMask.Down;
        if ((b & XInputRawState.ButtonDpadLeft) != 0) mask |= (uint)SaturnKeyMask.Left;
        if ((b & XInputRawState.ButtonDpadRight) != 0) mask |= (uint)SaturnKeyMask.Right;

        if (padType == SaturnPadType.Analog3D)
        {
            short lx = raw.ThumbLX;
            short ly = raw.ThumbLY;
            if (Math.Abs((int)lx) < deadzone) lx = 0;
            if (Math.Abs((int)ly) < deadzone) ly = 0;
            analogX = lx;
            // Saturn 3D Control Pad Y axis: invert XInput Y (+up -> -up)
            analogY = ly == short.MinValue ? short.MaxValue : (short)-ly;
            lTrig = (ushort)(raw.LeftTrigger * 257);
            rTrig = (ushort)(raw.RightTrigger * 257);
        }
        else
        {
            if (raw.ThumbLY > deadzone) mask |= (uint)SaturnKeyMask.Up;
            if (raw.ThumbLY < -deadzone) mask |= (uint)SaturnKeyMask.Down;
            if (raw.ThumbLX < -deadzone) mask |= (uint)SaturnKeyMask.Left;
            if (raw.ThumbLX > deadzone) mask |= (uint)SaturnKeyMask.Right;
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
