// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia.Threading;

namespace StormSaturn.UI.Views.Emulation;

/// <summary>
/// Unified 3-gesture state machine for Windows HUD Fast-Forward and Rewind buttons:
/// - Single short tap (&lt; 260ms): toggle ON / OFF immediately on release.
/// - Press-and-hold (&gt;= 260ms): momentary active while held, deactivates on release (never opens wheel).
/// - Fast double-tap (2nd down &lt;= 280ms after 1st short tap up): restores pre-tap state and opens radial wheel.
/// </summary>
public sealed class SpeedHotkeyGestureController
{
    public const int HoldThresholdMs = 260;
    public const int DoubleTapWindowMs = 280;

    private readonly Func<bool> _isCurrentlyActive;
    private readonly Action<bool> _onSetActive;
    private readonly Action _onOpenSpeedWheel;

    private bool _isPressed;
    private bool _holdActivated;
    private bool _awaitingSecondTap;
    private bool _consumedAsDoubleTap;
    private bool _preTapActive;

    private DispatcherTimer? _holdTimer;
    private DispatcherTimer? _doubleTapTimer;

    public SpeedHotkeyGestureController(
        Func<bool> isCurrentlyActive,
        Action<bool> onSetActive,
        Action onOpenSpeedWheel)
    {
        _isCurrentlyActive = isCurrentlyActive;
        _onSetActive = onSetActive;
        _onOpenSpeedWheel = onOpenSpeedWheel;
    }

    public void OnDown()
    {
        if (_awaitingSecondTap)
        {
            CancelDoubleTapTimer();
            _awaitingSecondTap = false;
            _consumedAsDoubleTap = true;
            _isPressed = true;
            _holdActivated = false;
            _onSetActive(_preTapActive);
            _onOpenSpeedWheel();
            return;
        }

        _preTapActive = _isCurrentlyActive();
        _isPressed = true;
        _holdActivated = false;
        _consumedAsDoubleTap = false;
        CancelHoldTimer();

        _holdTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(HoldThresholdMs) };
        _holdTimer.Tick += (_, _) =>
        {
            CancelHoldTimer();
            if (_isPressed && !_consumedAsDoubleTap)
            {
                _holdActivated = true;
                _onSetActive(true);
            }
        };
        _holdTimer.Start();
    }

    public void OnUp(bool insideBounds = true)
    {
        CancelHoldTimer();
        bool wasPressed = _isPressed;
        _isPressed = false;

        if (_consumedAsDoubleTap)
        {
            _consumedAsDoubleTap = false;
            return;
        }
        if (!wasPressed) return;

        if (_holdActivated)
        {
            _holdActivated = false;
            _awaitingSecondTap = false;
            _onSetActive(false);
            return;
        }

        if (!insideBounds)
        {
            _awaitingSecondTap = false;
            return;
        }

        bool next = !_preTapActive;
        _onSetActive(next);

        CancelDoubleTapTimer();
        _awaitingSecondTap = true;
        _doubleTapTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(DoubleTapWindowMs) };
        _doubleTapTimer.Tick += (_, _) =>
        {
            CancelDoubleTapTimer();
            _awaitingSecondTap = false;
        };
        _doubleTapTimer.Start();
    }

    public void OnCancel()
    {
        CancelHoldTimer();
        CancelDoubleTapTimer();
        bool wasHold = _holdActivated;
        _isPressed = false;
        _holdActivated = false;
        _awaitingSecondTap = false;
        _consumedAsDoubleTap = false;
        if (wasHold)
        {
            _onSetActive(false);
        }
    }

    private void CancelHoldTimer()
    {
        if (_holdTimer != null)
        {
            _holdTimer.Stop();
            _holdTimer = null;
        }
    }

    private void CancelDoubleTapTimer()
    {
        if (_doubleTapTimer != null)
        {
            _doubleTapTimer.Stop();
            _doubleTapTimer = null;
        }
    }
}
