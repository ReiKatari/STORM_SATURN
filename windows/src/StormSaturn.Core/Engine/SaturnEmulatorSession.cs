// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Diagnostics;
using StormSaturn.Core.Audio;
using StormSaturn.Core.Configuration;
using StormSaturn.Core.Input;
using StormSaturn.Core.Native;
using StormSaturn.Core.Paths;
using StormSaturn.Core.Subsystems;

namespace StormSaturn.Core.Engine;

public readonly record struct SaturnFrameMetrics(
    int Width,
    int Height,
    float TargetFps,
    float AspectRatio,
    double MeasuredFps,
    double FrameTimeMs,
    int RewindAvailableFrames,
    string ActiveCore,
    int DiscIndex,
    int DiscCount
);

/// <summary>
/// Thread-safe Sega Saturn emulation session driving storm_saturn_core.dll (5 Libretro cores)
/// OR launching bundled STORM Standalone Engine (Direct3D 12 acceleration).
/// </summary>
public sealed class SaturnEmulatorSession : IDisposable
{
    public const double NominalSaturnFps = 59.94;
    private const int StormMemBackupRam = 3;

    private readonly object _coreLock = new();
    private readonly object _frameLock = new();
    private readonly object _backupIoLock = new();
    private readonly WinMmAudioOutput _audioOut = new(48000);
    private readonly XInputGamepadService _gamepad = new();
    private readonly SaveStateService _saveStates = new();
    private readonly short[] _audioScratch = new short[8192 * 2];
    private readonly short[] _audioPending = new short[16384 * 2];
    private readonly byte[] _backupRamScratch = new byte[512 * 1024];
    private byte[]? _lastFlushedBackupRam;
    private long _backupWriteSeq;
    private long _lastWrittenBackupSeq;

    private nint _ctx;
    private Thread? _runnerThread;
    private Process? _ymirStandaloneProcess;
    private volatile bool _stopRequested;
    private volatile bool _isPaused;
    private volatile bool _isRunning;

    private uint _keyboardMask;
    private uint _overlayMask;
    private short _touchAnalogX;
    private short _touchAnalogY;
    private float _fastForwardMult = 1.0f;
    private float _rewindSpeedMultiplier = 1.0f;
    private volatile int _rewindInterval = 1;
    private float _rewindStepAccum;
    private volatile bool _swapPlayerPorts;
    private float _speedMultiplier = 1.0f;
    private bool _fastForwardActive;
    private volatile bool _keyboardRewindHeld;
    private volatile bool _gamepadRewindHeld;
    private volatile bool _pointerRewindHeld;
    private volatile bool _rewindToggleActive;
    private volatile bool _gamepadFastForwardHeld;
    private volatile bool _pointerFastForwardHeld;
    private volatile string _fastForwardMode = "toggle";
    private bool _wasRewinding;
    private readonly object _hotkeyMapLock = new();
    private Dictionary<string, string> _xinputHotkeyBindings = SaturnSettings.CreateDefaultXInputHotkeyBindings();
    private readonly HashSet<string> _activeXInputHotkeyActions = new(StringComparer.OrdinalIgnoreCase);

    private byte[] _frameBgra = new byte[320 * 224 * 4];
    private byte[] _prevFrameBgra = new byte[320 * 224 * 4];
    private int _frameWidth = 320;
    private int _frameHeight = 224;
    private float _targetFps = (float)NominalSaturnFps;
    private float _aspectRatio = 4f / 3f;
    private long _frameSeq;
    private long _lastFrameTicks;
    private long _framePeriodTicks = (long)Math.Round(Stopwatch.Frequency / NominalSaturnFps);
    private double _measuredFps = NominalSaturnFps;
    private double _lastFrameMs = 16.68;
    private string _activeCoreName = "STORM CORE";
    private SaturnCoreId _activeCoreId = SaturnCoreId.Unified;
    private SaturnConsoleModel _activeConsoleModel = SaturnConsoleModel.Auto;
    private SaturnPadType _activePadP1 = SaturnPadType.Standard6Btn;
    private SaturnPadType _activePadP2 = SaturnPadType.Standard6Btn;
    private int _gamepadDeadzonePct = 15;
    private string _activeGameKey = string.Empty;
    private string _activeBackupRamPath = string.Empty;
    private SaturnGameRecord? _activeGame;
    private volatile bool _rewindEnabled = true;
    private int _discCount = 1;
    private int _discIndex = 0;

    private bool _hardcoreMode;
    private RetroAchievementsService? _raService;
    private RaGameSessionInfo? _activeRaSession;
    private string _activeGameHash = string.Empty;
    private string _currentRichPresence = string.Empty;
    private Timer? _raPingTimer;
    private readonly Dictionary<uint, (int Value, int Target, string Formatted)> _measuredProgress = new();
    private readonly HashSet<uint> _primedAchievements = [];
    private readonly object _raStateLock = new();

    public bool IsRunning => _isRunning;
    public bool IsStandaloneRunning => _ymirStandaloneProcess is { HasExited: false };
    public bool IsPaused => _isPaused;
    public bool IsFastForward => _fastForwardActive;
    public bool IsEffectiveFastForward => _fastForwardActive || _gamepadFastForwardHeld || _pointerFastForwardHeld;
    public bool IsRewindActive => (_keyboardRewindHeld || _gamepadRewindHeld || _pointerRewindHeld || _rewindToggleActive) && !_hardcoreMode;
    public bool IsRewindToggled => _rewindToggleActive && !_hardcoreMode;
    public bool IsHardcoreMode => _hardcoreMode;
    public float FastForwardMultiplier => _fastForwardMult;
    public float SpeedMultiplier => _speedMultiplier;
    public double MeasuredFps => _measuredFps;
    public float TargetFps => _targetFps;
    public SaturnPadType ActivePadP1 => _activePadP1;
    public nint NativeContext => _ctx;
    public string ActiveGameKey => _activeGameKey;
    public string ActiveCoreName => _activeCoreName;
    public SaturnCoreId ActiveCoreId => _activeCoreId;
    public string LoadedRaHash { get; private set; } = string.Empty;
    public string CurrentRichPresence => _currentRichPresence;
    public int DiscCount => _discCount;
    public int DiscIndex => _discIndex;
    public XInputGamepadService Gamepad => _gamepad;
    public SaveStateService SaveStates => _saveStates;

    public event Action<SaturnFrameMetrics>? FrameCompleted;
    public event Action<string>? StatusMessage;
    public event Action<string>? XInputHotkeyTriggered;
    public event Action? StandaloneExited;
    public event Action<RaAchievementInfo, bool>? RaAchievementUnlocked;
    public event Action<uint, string, bool>? RaChallengePrimedChanged;
    public event Action<uint, string, int, int, string>? RaMeasuredProgressUpdated;
    public event Action<uint, string, int, string, SaturnRaEventType>? RaLeaderboardUpdated;
    public event Action<string>? RaRichPresenceUpdated;
    public event Action<RaGameSessionInfo, bool>? RaSessionActivated;

    public SaturnEmulatorSession()
    {
        if (NativeSaturnInterop.IsAvailable)
        {
            _ctx = NativeSaturnInterop.storm_saturn_create();
        }
    }

    public IReadOnlyDictionary<uint, (int Value, int Target, string Formatted)> GetMeasuredProgressSnapshot()
    {
        lock (_raStateLock) return new Dictionary<uint, (int, int, string)>(_measuredProgress);
    }

    public IReadOnlySet<uint> GetPrimedAchievementsSnapshot()
    {
        lock (_raStateLock) return new HashSet<uint>(_primedAchievements);
    }

    public static SaturnCoreId ResolveCoreForGame(SaturnGameRecord game, SaturnSettings settings)
    {
        if (!string.IsNullOrWhiteSpace(game.FilePath) &&
            settings.PerGameCores.TryGetValue(game.FilePath, out int coreInt) &&
            Enum.IsDefined(typeof(SaturnCoreId), coreInt))
        {
            return (SaturnCoreId)coreInt;
        }
        return settings.PreferredCore;
    }

    public static SaturnConsoleModel ResolveConsoleModelForGame(SaturnGameRecord? game, SaturnSettings settings)
    {
        if (game != null && !string.IsNullOrWhiteSpace(game.FilePath) &&
            settings.PerGameConsoleModels.TryGetValue(game.FilePath, out int modelInt) &&
            Enum.IsDefined(typeof(SaturnConsoleModel), modelInt))
        {
            var ov = (SaturnConsoleModel)modelInt;
            if (ov != SaturnConsoleModel.Auto) return ov;
        }

        if (settings.ConsoleModel != SaturnConsoleModel.Auto)
        {
            return settings.ConsoleModel;
        }

        return game?.PlatformKind switch
        {
            SaturnPlatformKind.SegaStv => SaturnConsoleModel.SegaStv,
            _ => SaturnConsoleModel.SegaSaturn,
        };
    }

    public unsafe void ApplySettings(
        SaturnSettings settings,
        SaturnCoreId? coreOverride = null,
        bool hardcoreActive = false,
        SaturnConsoleModel? consoleModelOverride = null,
        SaturnGameRecord? gameOverride = null)
    {
        var effGame = gameOverride ?? _activeGame;
        bool effHardcore = hardcoreActive || _hardcoreMode;
        _activePadP1 = settings.PadTypeP1;
        _activePadP2 = settings.PadTypeP2;
        _gamepadDeadzonePct = Math.Clamp(settings.GamepadDeadzonePct, 5, 40);
        _audioOut.IsMuted = settings.AudioMuted;
        _audioOut.Volume = Math.Clamp(settings.MasterVolume, 0f, 2f);
        _audioOut.StereoPanoramaLevel = Math.Clamp(settings.AudioStereoPanorama, 0, 12);
        _fastForwardMult = Math.Clamp(effGame?.OverrideFastForwardMultiplier ?? settings.FastForwardMultiplier, 1f, 8f);
        _rewindSpeedMultiplier = Math.Clamp(settings.RewindSpeedMultiplier, 0.5f, 4.0f);
        _rewindEnabled = (effGame?.OverrideRewindEnabled ?? settings.RewindEnabled) && !effHardcore;
        _swapPlayerPorts = settings.SwapPlayerPorts;
        UpdateXInputHotkeys(settings);

        if (_ctx == nint.Zero || !NativeSaturnInterop.IsAvailable) return;

        StormSaturnConfig cfg = default;
        NativeSaturnInterop.storm_saturn_get_default_config(&cfg);

        SaturnConsoleModel consoleModel = consoleModelOverride ?? settings.ConsoleModel;
        if (consoleModel == SaturnConsoleModel.Auto)
        {
            consoleModel = SaturnConsoleModel.SegaSaturn;
        }
        _activeConsoleModel = consoleModel;

        SaturnCoreId chosenCore = coreOverride ?? settings.PreferredCore;
        if (chosenCore == SaturnCoreId.YmirStandalone) chosenCore = SaturnCoreId.Emir;
        if (chosenCore == SaturnCoreId.Unified && !NativeSaturnInterop.HasUnifiedCompilerApi)
        {
            chosenCore = SaturnCoreCatalog.ResolveUnifiedFallbackCore(settings.ExecutionProfile, consoleModel);
        }

        cfg.core_id = (int)chosenCore;
        cfg.resolution_scale = Math.Clamp(settings.ResolutionScale, 1, 8);
        cfg.region = (int)settings.Region;
        cfg.cartridge = (int)settings.Cartridge;
        cfg.pad_type_p1 = (int)settings.PadTypeP1;
        cfg.pad_type_p2 = (int)settings.PadTypeP2;
        cfg.hle_bios_fallback = settings.HleBiosFallback ? 1 : 0;
        cfg.deinterlace = settings.Deinterlace ? 1 : 0;
        cfg.transparent_mesh = settings.TransparentMesh ? 1 : 0;
        cfg.sh2_cache_emulation = settings.Sh2CacheEmulation ? 1 : 0;
        cfg.threaded_vdp = settings.ThreadedVdp ? 1 : 0;
        cfg.overscan_crop = Math.Clamp(settings.OverscanCrop, 0, 2);
        cfg.first_scanline = Math.Clamp(settings.FirstScanline, 0, 40);
        cfg.last_scanline = Math.Clamp(settings.LastScanline, 200, 239);
        cfg.widescreen_16_9 = settings.Widescreen169 ? 1 : 0;
        cfg.frame_skip = Math.Clamp(settings.FrameSkip, 0, 3);
        cfg.video_filter = (int)(effGame?.OverrideVideoFilter ?? settings.VideoFilter);
        cfg.depth_3d_mode = (int)settings.Depth3DMode;
        cfg.depth_3d_strength = Math.Clamp(settings.Depth3DStrength, 0, 100);
        cfg.master_volume = Math.Clamp(settings.MasterVolume, 0f, 2.0f);
        cfg.audio_interp_mode = Math.Clamp(settings.AudioInterpMode, 0, 2);
        cfg.rewind_enabled = _rewindEnabled ? 1 : 0;
        cfg.rewind_buffer_mb = Math.Clamp(settings.RewindBufferMb, 16, 256);
        cfg.rewind_interval = Math.Clamp(settings.RewindInterval, 1, 16);
        _rewindInterval = Math.Clamp(settings.RewindInterval <= 0 ? 1 : settings.RewindInterval, 1, 16);

        string biosDir = !string.IsNullOrWhiteSpace(settings.CustomBiosDirectory) && Directory.Exists(settings.CustomBiosDirectory)
            ? settings.CustomBiosDirectory
            : SaturnPaths.BiosDirectory;
        cfg.SetCoresDir(SaturnPaths.BundledCoresDirectory);
        cfg.SetSystemDir(biosDir);
        cfg.SetSaveDir(SaturnPaths.SavesDirectory);

        int effOverclock = effHardcore ? 100 : Math.Clamp(settings.Sh2OverclockPct, 50, 200);
        int effCompilerMode = settings.StormCompilerEnabled
            ? (int)settings.CompilerMode
            : (int)SaturnCompilerMode.Off;

        lock (_coreLock)
        {
            BiosService.SyncAllAliases(biosDir);
            NativeSaturnInterop.TrySetConsoleModel(_ctx, (int)consoleModel);
            NativeSaturnInterop.storm_saturn_set_config(_ctx, &cfg);
            NativeSaturnInterop.TrySetCompilerConfig(
                _ctx,
                effCompilerMode,
                Math.Clamp(settings.JitCacheMb, 16, 512),
                effOverclock,
                settings.ThreadedVdp ? 1 : 0,
                settings.ThreadedScsp ? 1 : 0,
                settings.RbgCompute ? 1 : 0,
                settings.FastCd ? 1 : 0,
                (int)settings.ExecutionProfile);
            NativeSaturnInterop.storm_saturn_set_compiler_options(
                _ctx,
                settings.StormCompilerEnabled ? 1 : 0,
                (int)settings.PerformanceMode,
                effOverclock);
            RefreshVideoInfoLocked();
        }
    }

    public string GetCompilerTelemetry()
    {
        if (_ctx == nint.Zero || !NativeSaturnInterop.IsAvailable) return string.Empty;
        lock (_coreLock)
        {
            return NativeSaturnInterop.TryGetCompilerTelemetry(_ctx);
        }
    }

    public unsafe bool LoadAndStartGame(
        SaturnGameRecord game,
        SaturnSettings settings,
        SaturnCheatService cheatService,
        RetroAchievementsService raService)
    {
        Stop();
        string effectiveDiscPath = !string.IsNullOrWhiteSpace(game.ResolvedStreamFilePath) && File.Exists(game.ResolvedStreamFilePath)
            ? game.ResolvedStreamFilePath
            : game.FilePath;
        if (!File.Exists(effectiveDiscPath)) return false;

        SaturnCoreId core = ResolveCoreForGame(game, settings);
        _activeCoreId = core;
        _activeCoreName = SaturnCoreCatalog.GetDescriptor(core).DisplayName;
        _activeGameKey = !string.IsNullOrWhiteSpace(game.FileName) ? game.FileName : game.ProductId;

        if (core == SaturnCoreId.YmirStandalone)
        {
            return LaunchYmirStandalone(game, settings, effectiveDiscPath);
        }

        if (_ctx == nint.Zero || !NativeSaturnInterop.IsAvailable) return false;

        _raService = raService;
        _hardcoreMode = raService.IsEnabled && raService.IsHardcoreMode;
        _raService.SetActiveCore(core);
        LoadedRaHash = string.Empty;
        _activeGame = game;
        SaturnConsoleModel consoleModel = ResolveConsoleModelForGame(game, settings);
        ApplySettings(settings, core, _hardcoreMode, consoleModel, game);

        lock (_coreLock)
        {
            NativeSaturnInterop.storm_saturn_ra_clear_all(_ctx);
            NativeSaturnInterop.storm_saturn_set_hardcore_mode(_ctx, 0);
            NativeSaturnInterop.TrySetConsoleModel(_ctx, (int)consoleModel);

            string launchPath = StormSaturn.Core.Library.SaturnLibraryService.ResolvePlayableDiscPath(effectiveDiscPath, game.PlatformKind);
            int rc = NativeSaturnInterop.storm_saturn_load_game(_ctx, launchPath);
            if (rc != 0) return false;

            NativeSaturnInterop.storm_saturn_set_hardcore_mode(_ctx, _hardcoreMode ? 1 : 0);

            StormSaturnDiscInfo info = default;
            if (NativeSaturnInterop.storm_saturn_get_disc_info(_ctx, &info) == 0)
            {
                string cName = info.GetActiveCoreName();
                if (!string.IsNullOrWhiteSpace(cName)) _activeCoreName = cName;
            }

            _discCount = Math.Max(1, NativeSaturnInterop.storm_saturn_disc_get_count(_ctx));
            _discIndex = Math.Max(0, NativeSaturnInterop.storm_saturn_disc_get_index(_ctx));

            string? loadedHash = NativeSaturnInterop.GetLoadedRaHash(_ctx);
            LoadedRaHash = !string.IsNullOrWhiteSpace(loadedHash)
                ? loadedHash
                : raService.ComputeDiscHash(launchPath);

            _activeBackupRamPath = SaturnPaths.GetBackupRamPath(_activeGameKey);
            _lastFlushedBackupRam = null;
            if (File.Exists(_activeBackupRamPath))
            {
                NativeSaturnInterop.storm_saturn_load_backup_ram(_ctx, _activeBackupRamPath);
            }

            int rate = NativeSaturnInterop.storm_saturn_get_audio_sample_rate(_ctx);
            if (rate > 8000) _audioOut.EnsureSampleRate(rate);

            RefreshVideoInfoLocked();

            bool cheatsAllowed = !_hardcoreMode && raService.IsFeatureAllowedInCurrentMode("cheats");
            cheatService.LoadCheatsForGame(_activeGameKey);
            cheatService.ApplyToNative(_ctx, cheatsAllowed);
        }

        _isPaused = false;
        _fastForwardActive = false;
        _keyboardRewindHeld = false;
        _gamepadRewindHeld = false;
        _pointerRewindHeld = false;
        _rewindToggleActive = false;
        _gamepadFastForwardHeld = false;
        _pointerFastForwardHeld = false;
        _wasRewinding = false;
        _activeXInputHotkeyActions.Clear();
        _speedMultiplier = 1.0f;
        _stopRequested = false;
        _isRunning = true;
        _audioOut.BeginHighResTimer();

        _runnerThread = new Thread(EmulationLoop)
        {
            IsBackground = true,
            Name = "STORM_SATURN_EmuLoop",
            Priority = ThreadPriority.AboveNormal
        };
        _runnerThread.Start();
        return true;
    }

    private bool LaunchYmirStandalone(SaturnGameRecord game, SaturnSettings settings, string effectiveDiscPath)
    {
        string exePath = SaturnCoreCatalog.ResolveYmirStandaloneExe(settings.YmirStandalonePath);
        if (!File.Exists(exePath))
        {
            StatusMessage?.Invoke($"STORM STANDALONE ENGINE not found at {exePath}");
            return false;
        }

        string ymirDir = Path.GetDirectoryName(exePath) ?? SaturnPaths.YmirStandaloneDirectory;
        string biosDir = !string.IsNullOrWhiteSpace(settings.CustomBiosDirectory) && Directory.Exists(settings.CustomBiosDirectory)
            ? settings.CustomBiosDirectory
            : SaturnPaths.BiosDirectory;
        string profileDir = Path.Combine(SaturnPaths.ConfigDirectory, "ymir_standalone");
        Directory.CreateDirectory(profileDir);

        // Write Ymir TOML config enabling D3D12 hardware acceleration & pointing to STORM SATURN BIOS + Saves
        try
        {
            string ymirToml = Path.Combine(profileDir, "Ymir.toml");
            string tomlContent = $"""
            [General]
            PauseWhenUnfocused = false

            [System]
            AutoDetectRegion = true

            [Video]
            Backend = "Direct3D 12"
            Deinterlace = {(settings.Deinterlace ? "true" : "false")}
            TransparentMeshes = {(settings.TransparentMesh ? "true" : "false")}

            [Paths]
            IPLROMImages = "{biosDir.Replace("\\", "/")}"
            BackupMemory = "{SaturnPaths.SavesDirectory.Replace("\\", "/")}"
            SaveStates = "{SaturnPaths.StatesDirectory.Replace("\\", "/")}"
            """;
            File.WriteAllText(ymirToml, tomlContent);
        }
        catch { }

        try
        {
            var psi = new ProcessStartInfo
            {
                FileName = exePath,
                WorkingDirectory = ymirDir,
                UseShellExecute = false
            };
            psi.ArgumentList.Add("-d");
            psi.ArgumentList.Add(effectiveDiscPath);
            psi.ArgumentList.Add("-p");
            psi.ArgumentList.Add(profileDir);

            _ymirStandaloneProcess = Process.Start(psi);
            if (_ymirStandaloneProcess == null) return false;
            _ymirStandaloneProcess.EnableRaisingEvents = true;
            _ymirStandaloneProcess.Exited += (_, _) =>
            {
                _isRunning = false;
                StandaloneExited?.Invoke();
            };

            _isRunning = true;
            StatusMessage?.Invoke($"Launched STORM STANDALONE ENGINE (D3D12): {game.GetDisplayTitle()}");
            return true;
        }
        catch (Exception ex)
        {
            StatusMessage?.Invoke($"Failed to launch STORM STANDALONE ENGINE: {ex.Message}");
            return false;
        }
    }

    public void Stop()
    {
        StopRaPingTimer();
        _stopRequested = true;
        _isRunning = false;

        if (_ymirStandaloneProcess != null)
        {
            try
            {
                if (!_ymirStandaloneProcess.HasExited) _ymirStandaloneProcess.Kill(entireProcessTree: true);
                _ymirStandaloneProcess.Dispose();
            }
            catch { }
            _ymirStandaloneProcess = null;
        }

        if (_runnerThread != null && _runnerThread.IsAlive)
        {
            _runnerThread.Join(1800);
        }
        _runnerThread = null;
        _gamepad.StopRumble();
        _audioOut.ResetQueue();
        _audioOut.EndHighResTimer();

        lock (_raStateLock)
        {
            _activeRaSession = null;
            _activeGameHash = string.Empty;
            _currentRichPresence = string.Empty;
            _measuredProgress.Clear();
            _primedAchievements.Clear();
        }
        LoadedRaHash = string.Empty;
        _activeGame = null;

        lock (_coreLock)
        {
            FlushBackupRamLocked();
            if (_ctx != nint.Zero && NativeSaturnInterop.IsAvailable)
            {
                NativeSaturnInterop.storm_saturn_ra_clear_all(_ctx);
                NativeSaturnInterop.storm_saturn_unload_game(_ctx);
            }
        }
    }

    public void SetPaused(bool paused)
    {
        _isPaused = paused;
        if (paused)
        {
            _keyboardRewindHeld = false;
            _gamepadRewindHeld = false;
            _pointerRewindHeld = false;
            _rewindToggleActive = false;
            _gamepadFastForwardHeld = false;
            _pointerFastForwardHeld = false;
            _wasRewinding = false;
            _audioOut.ResetQueue();
            lock (_coreLock) FlushBackupRamLocked();
        }
    }

    public void Reset()
    {
        lock (_coreLock)
        {
            if (_ctx != nint.Zero && _isRunning && NativeSaturnInterop.IsAvailable)
            {
                FlushBackupRamLocked();
                NativeSaturnInterop.storm_saturn_reset(_ctx);
                NativeSaturnInterop.storm_saturn_ra_reset(_ctx);
            }
        }
        lock (_raStateLock)
        {
            _measuredProgress.Clear();
            _primedAchievements.Clear();
        }
        StatusMessage?.Invoke("Saturn console reset");
    }

    public bool SwapDisc(int newIndex)
    {
        lock (_coreLock)
        {
            if (_ctx == nint.Zero || !_isRunning || !NativeSaturnInterop.IsAvailable) return false;
            if (NativeSaturnInterop.storm_saturn_disc_swap(_ctx, newIndex) == 0)
            {
                _discIndex = Math.Max(0, NativeSaturnInterop.storm_saturn_disc_get_index(_ctx));
                _discCount = Math.Max(1, NativeSaturnInterop.storm_saturn_disc_get_count(_ctx));
                StatusMessage?.Invoke($"Swapped to Disc {_discIndex + 1} / {_discCount}");
                return true;
            }
            return false;
        }
    }

    public void SetKeyboardMask(uint mask) => _keyboardMask = mask;
    public void SetOverlayMask(uint mask) => _overlayMask = mask;
    public void SetTouchAnalog(short lx, short ly) { _touchAnalogX = lx; _touchAnalogY = ly; }
    public void SetKeyboardRewindHeld(bool held)
    {
        if (held && !_hardcoreMode)
        {
            _fastForwardActive = false;
            if (_speedMultiplier > 1.01f) _speedMultiplier = 1.0f;
        }
        _keyboardRewindHeld = held;
    }

    public void SetPointerRewindHeld(bool held)
    {
        if (held && !_hardcoreMode)
        {
            _fastForwardActive = false;
            if (_speedMultiplier > 1.01f) _speedMultiplier = 1.0f;
        }
        _pointerRewindHeld = held;
    }

    public void SetRewindToggled(bool active)
    {
        if (_hardcoreMode || !active)
        {
            _rewindToggleActive = false;
            if (_hardcoreMode && active)
            {
                StatusMessage?.Invoke("Rewind is disabled in RetroAchievements Hardcore mode");
            }
            return;
        }
        _fastForwardActive = false;
        if (_speedMultiplier > 1.01f) _speedMultiplier = 1.0f;
        _rewindToggleActive = true;
    }

    public void SetPointerFastForwardHeld(bool held)
    {
        if (held) _rewindToggleActive = false;
        _pointerFastForwardHeld = held;
    }

    public void SetRewindSpeedMultiplier(float mult) => _rewindSpeedMultiplier = Math.Clamp(mult, 0.5f, 4.0f);

    public void SetSwapPlayerPorts(bool swap) => _swapPlayerPorts = swap;

    public void UpdateXInputHotkeys(SaturnSettings settings)
    {
        lock (_hotkeyMapLock)
        {
            _fastForwardMode = string.Equals(settings.FastForwardMode, "hold", StringComparison.OrdinalIgnoreCase)
                ? "hold"
                : "toggle";
            _xinputHotkeyBindings = settings.XInputHotkeyBindings != null
                ? new Dictionary<string, string>(settings.XInputHotkeyBindings, StringComparer.OrdinalIgnoreCase)
                : SaturnSettings.CreateDefaultXInputHotkeyBindings();
        }
    }

    private void ProcessXInputHotkeys(in XInputRawState rawP1, bool paused)
    {
        if (!rawP1.Connected)
        {
            _activeXInputHotkeyActions.Clear();
            _gamepadRewindHeld = false;
            _gamepadFastForwardHeld = false;
            return;
        }

        Dictionary<string, string> bindings;
        string ffMode;
        lock (_hotkeyMapLock)
        {
            bindings = _xinputHotkeyBindings;
            ffMode = _fastForwardMode;
        }

        if (paused)
        {
            _gamepadRewindHeld = false;
            _gamepadFastForwardHeld = false;
        }

        foreach (var kv in bindings)
        {
            string action = kv.Key;
            string token = kv.Value;
            if (paused && !string.Equals(action, "OpenMenu", StringComparison.OrdinalIgnoreCase))
            {
                _activeXInputHotkeyActions.Remove(action);
                continue;
            }

            bool wasActive = _activeXInputHotkeyActions.Contains(action);
            bool isActive = rawP1.IsTokenActive(token, wasActive);
            if (isActive == wasActive) continue;

            if (isActive)
            {
                _activeXInputHotkeyActions.Add(action);
                if (string.Equals(action, "Rewind", StringComparison.OrdinalIgnoreCase))
                {
                    if (_hardcoreMode)
                    {
                        StatusMessage?.Invoke("Rewind is disabled in RetroAchievements Hardcore mode");
                    }
                    else
                    {
                        _gamepadRewindHeld = true;
                    }
                }
                else if (string.Equals(action, "HoldFastForward", StringComparison.OrdinalIgnoreCase))
                {
                    _gamepadFastForwardHeld = true;
                }
                else if (string.Equals(action, "FastForward", StringComparison.OrdinalIgnoreCase))
                {
                    if (string.Equals(ffMode, "hold", StringComparison.OrdinalIgnoreCase))
                    {
                        _gamepadFastForwardHeld = true;
                    }
                    else
                    {
                        XInputHotkeyTriggered?.Invoke("FastForwardToggle");
                    }
                }
                else
                {
                    XInputHotkeyTriggered?.Invoke(action);
                }
            }
            else
            {
                _activeXInputHotkeyActions.Remove(action);
                if (string.Equals(action, "Rewind", StringComparison.OrdinalIgnoreCase))
                {
                    _gamepadRewindHeld = false;
                }
                else if (string.Equals(action, "HoldFastForward", StringComparison.OrdinalIgnoreCase))
                {
                    _gamepadFastForwardHeld = false;
                }
                else if (string.Equals(action, "FastForward", StringComparison.OrdinalIgnoreCase) &&
                         string.Equals(ffMode, "hold", StringComparison.OrdinalIgnoreCase))
                {
                    _gamepadFastForwardHeld = false;
                }
            }
        }
    }

    public void SetFastForward(bool enabled, float multiplier = 3.0f)
    {
        float nextSpeed = enabled ? Math.Clamp(multiplier, 1.0f, 8.0f) : 1.0f;
        SetSpeedMultiplier(nextSpeed);
    }

    public bool SetSpeedMultiplier(float multiplier)
    {
        float clamped = Math.Clamp(multiplier, 0.25f, 8.0f);
        if (_hardcoreMode && clamped < 1.0f)
        {
            _speedMultiplier = 1.0f;
            _fastForwardActive = false;
            lock (_coreLock)
            {
                if (_ctx != nint.Zero && NativeSaturnInterop.IsAvailable)
                {
                    NativeSaturnInterop.storm_saturn_set_fast_forward(_ctx, 1.0f);
                }
            }
            StatusMessage?.Invoke("Slowdown (<1.0x) is blocked while RetroAchievements Hardcore mode is active.");
            return false;
        }

        _speedMultiplier = clamped;
        _fastForwardActive = clamped > 1.01f;
        if (_fastForwardActive)
        {
            _rewindToggleActive = false;
        }
        if (clamped > 1.5f || clamped < 0.99f)
        {
            _audioOut.ResetQueue();
        }
        if (_isPaused)
        {
            _measuredFps = Math.Max(30.0, _targetFps) * clamped;
        }
        lock (_coreLock)
        {
            if (_ctx != nint.Zero && NativeSaturnInterop.IsAvailable)
            {
                NativeSaturnInterop.storm_saturn_set_fast_forward(_ctx, clamped);
            }
        }
        return true;
    }

    public bool SaveState(int slot)
    {
        lock (_coreLock)
        {
            if (_ctx == nint.Zero || !_isRunning) return false;
            CopyFrameLocked();
            bool ok;
            lock (_frameLock)
            {
                ok = _saveStates.SaveSlot(_ctx, _activeGameKey, slot, _hardcoreMode, _frameBgra, _frameWidth, _frameHeight);
            }
            if (ok)
            {
                FlushBackupRamLocked();
                StatusMessage?.Invoke(slot == 0 ? "Quick state saved" : $"Saved to Slot {slot}");
            }
            return ok;
        }
    }

    public bool LoadState(int slot)
    {
        if (_hardcoreMode)
        {
            StatusMessage?.Invoke("Load state is disabled in RetroAchievements Hardcore mode");
            return false;
        }
        lock (_coreLock)
        {
            if (_ctx == nint.Zero || !_isRunning) return false;
            bool ok = _saveStates.LoadSlot(_ctx, _activeGameKey, slot, _hardcoreMode);
            if (ok)
            {
                CopyFrameLocked();
                StatusMessage?.Invoke(slot == 0 ? "Quick state loaded" : $"Loaded Slot {slot}");
            }
            return ok;
        }
    }

    public bool RewindStep()
    {
        if (_hardcoreMode)
        {
            StatusMessage?.Invoke("Rewind is disabled in RetroAchievements Hardcore mode");
            return false;
        }
        lock (_coreLock)
        {
            if (_ctx == nint.Zero || !_isRunning || !NativeSaturnInterop.IsAvailable) return false;
            if (!_rewindEnabled) return false;
            if (NativeSaturnInterop.storm_saturn_rewind_step(_ctx) == 0)
            {
                CopyFrameLocked();
                return true;
            }
            return false;
        }
    }

    public void SetHardcoreMode(bool enabled, SaturnSettings settings, SaturnCheatService cheatService, RetroAchievementsService raService)
    {
        bool prevHardcore = _hardcoreMode;
        _hardcoreMode = enabled && raService.IsEnabled;
        if (_hardcoreMode && _speedMultiplier < 1.0f)
        {
            SetSpeedMultiplier(1.0f);
        }

        lock (_coreLock)
        {
            if (_ctx != nint.Zero && NativeSaturnInterop.IsAvailable)
            {
                if (_hardcoreMode && !prevHardcore && _isRunning)
                {
                    // Full core reset + clear cheats + ra_reset() + storm_saturn_set_hardcore_mode(ctx, 1)
                    FlushBackupRamLocked();
                    NativeSaturnInterop.storm_saturn_cheats_clear(_ctx);
                    cheatService.ApplyToNative(_ctx, false);
                    NativeSaturnInterop.storm_saturn_set_hardcore_mode(_ctx, 1);
                    NativeSaturnInterop.storm_saturn_reset(_ctx);
                    NativeSaturnInterop.storm_saturn_ra_reset(_ctx);
                }
                else
                {
                    NativeSaturnInterop.storm_saturn_set_hardcore_mode(_ctx, _hardcoreMode ? 1 : 0);
                    bool cheatsAllowed = !_hardcoreMode && raService.IsFeatureAllowedInCurrentMode("cheats");
                    cheatService.ApplyToNative(_ctx, cheatsAllowed);
                }
            }
        }

        if (_hardcoreMode && !prevHardcore && _isRunning)
        {
            lock (_raStateLock)
            {
                _measuredProgress.Clear();
                _primedAchievements.Clear();
            }
            RefreshRaRuntimeRules();
            RaGameSessionInfo? activeSess;
            string hash;
            lock (_raStateLock) { activeSess = _activeRaSession; hash = _activeGameHash; }
            if (activeSess != null)
            {
                _ = raService.StartSessionAsync(activeSess.GameId, hash, true);
            }
            StatusMessage?.Invoke("RetroAchievements Hardcore mode enabled (console & RA runtime reset).");
        }
        else if (!_hardcoreMode && prevHardcore && _isRunning)
        {
            RefreshRaRuntimeRules();
        }

        ApplySettings(settings, _activeCoreId, _hardcoreMode);
    }

    public void RefreshRaRuntimeRules()
    {
        if (_ctx == nint.Zero || _raService == null || !NativeSaturnInterop.IsAvailable) return;
        RaGameSessionInfo? session;
        lock (_raStateLock) session = _activeRaSession;
        if (session == null) return;

        lock (_coreLock)
        {
            ActivateRaRulesLocked(session);
        }
    }

    private void ActivateRaRulesLocked(RaGameSessionInfo session)
    {
        if (_ctx == nint.Zero || _raService == null || !NativeSaturnInterop.IsAvailable) return;
        NativeSaturnInterop.storm_saturn_ra_clear_all(_ctx);
        NativeSaturnInterop.storm_saturn_set_hardcore_mode(_ctx, _hardcoreMode ? 1 : 0);
        foreach (var ach in session.Achievements)
        {
            if (ach.Flags != 3 && ach.Flags != 5) continue;
            if (ach.Flags == 5 && !_raService.UnofficialEnabled) continue;
            if (string.IsNullOrWhiteSpace(ach.MemAddr)) continue;
            bool alreadyDone = _hardcoreMode ? ach.UnlockedHardcore : (ach.Unlocked || ach.UnlockedHardcore);
            if (!alreadyDone || _raService.EncoreEnabled)
            {
                NativeSaturnInterop.storm_saturn_ra_activate_achievement(_ctx, (uint)ach.Id, ach.MemAddr);
            }
        }
        if (_raService.LeaderboardsEnabled && _hardcoreMode)
        {
            foreach (var lb in session.Leaderboards)
            {
                if (!string.IsNullOrWhiteSpace(lb.Mem))
                {
                    NativeSaturnInterop.storm_saturn_ra_activate_leaderboard(_ctx, (uint)lb.Id, lb.Mem, lb.Format);
                }
            }
        }
        if (_raService.IsRichPresenceEnabled && !string.IsNullOrWhiteSpace(session.RichPresencePatch))
        {
            NativeSaturnInterop.storm_saturn_ra_activate_rich_presence(_ctx, session.RichPresencePatch);
        }
    }

    public async Task ActivateRaSessionAsync(RaGameSessionInfo session, string gameHash)
    {
        if (_ctx == nint.Zero || _raService == null || !NativeSaturnInterop.IsAvailable) return;

        lock (_raStateLock)
        {
            _activeRaSession = session;
            _activeGameHash = gameHash ?? string.Empty;
            _measuredProgress.Clear();
            _primedAchievements.Clear();
        }

        lock (_coreLock)
        {
            ActivateRaRulesLocked(session);
        }

        await _raService.StartSessionAsync(session.GameId, gameHash ?? string.Empty, _hardcoreMode).ConfigureAwait(false);
        StartRaPingTimer();
        RaSessionActivated?.Invoke(session, _hardcoreMode);
    }

    public void PollRaEvents()
    {
        if (_ctx == nint.Zero || !_isRunning || _raService == null || !NativeSaturnInterop.IsAvailable) return;
        RaGameSessionInfo? session;
        string gameHash;
        lock (_raStateLock)
        {
            session = _activeRaSession;
            gameHash = _activeGameHash;
        }
        if (session == null) return;

        for (int i = 0; i < 32; i++)
        {
            StormSaturnRaEvent ev;
            lock (_coreLock)
            {
                if (!NativeSaturnInterop.PollRaEvent(_ctx, out ev)) break;
            }
            var evType = (SaturnRaEventType)ev.type;
            string fmt = ev.GetFormatted();
            var ach = session.Achievements.FirstOrDefault(a => a.Id == (int)ev.id);
            string achTitle = ach?.Title ?? $"Achievement #{ev.id}";

            switch (evType)
            {
                case SaturnRaEventType.AchTriggered:
                    // Unofficial (Flags == 5) is ALWAYS Casual (never submits h=1)
                    bool effHardcore = (ach?.Flags == 5) ? false : _hardcoreMode;
                    bool alreadyUnlocked = ach != null && (effHardcore ? ach.UnlockedHardcore : (ach.Unlocked || ach.UnlockedHardcore));
                    if (ach != null) RaAchievementUnlocked?.Invoke(ach, effHardcore);
                    if (!(alreadyUnlocked && _raService.EncoreEnabled))
                    {
                        _ = _raService.AwardAchievementAsync((int)ev.id, effHardcore, gameHash);
                    }
                    break;
                case SaturnRaEventType.AchPrimed:
                    lock (_raStateLock) _primedAchievements.Add(ev.id);
                    RaChallengePrimedChanged?.Invoke(ev.id, achTitle, true);
                    break;
                case SaturnRaEventType.AchUnprimed:
                    lock (_raStateLock) _primedAchievements.Remove(ev.id);
                    RaChallengePrimedChanged?.Invoke(ev.id, achTitle, false);
                    break;
                case SaturnRaEventType.AchMeasured:
                    lock (_raStateLock) _measuredProgress[ev.id] = (ev.value, ev.target, fmt);
                    RaMeasuredProgressUpdated?.Invoke(ev.id, achTitle, ev.value, ev.target, fmt);
                    break;
                case SaturnRaEventType.LboardTriggered:
                case SaturnRaEventType.LboardStarted:
                case SaturnRaEventType.LboardUpdated:
                case SaturnRaEventType.LboardCanceled:
                    var lb = session.Leaderboards.FirstOrDefault(l => l.Id == (int)ev.id);
                    string lbTitle = lb?.Title ?? $"Leaderboard #{ev.id}";
                    RaLeaderboardUpdated?.Invoke(ev.id, lbTitle, ev.value, fmt, evType);
                    if (evType == SaturnRaEventType.LboardTriggered && _hardcoreMode)
                    {
                        _ = _raService.SubmitLeaderboardAsync((int)ev.id, ev.value, gameHash, _hardcoreMode);
                    }
                    break;
            }
        }
    }

    public int CopyCurrentFrameBgra(ref byte[] dst, out int width, out int height)
    {
        lock (_frameLock)
        {
            width = _frameWidth;
            height = _frameHeight;
            int need = width * height * 4;
            if (dst.Length != need) dst = new byte[need];
            Buffer.BlockCopy(_frameBgra, 0, dst, 0, Math.Min(need, _frameBgra.Length));
            return need;
        }
    }

    public bool CopyFramePairBgra(ref byte[] prevDst, ref byte[] currDst, out int width, out int height, out long seq, out float progress)
    {
        lock (_frameLock)
        {
            width = _frameWidth;
            height = _frameHeight;
            seq = _frameSeq;
            int need = width * height * 4;
            if (need <= 0 || _frameBgra.Length < need || _frameSeq <= 0)
            {
                progress = 0f;
                return false;
            }
            if (currDst.Length != need) currDst = new byte[need];
            if (prevDst.Length != need) prevDst = new byte[need];

            Buffer.BlockCopy(_frameBgra, 0, currDst, 0, need);
            if (_prevFrameBgra.Length >= need)
                Buffer.BlockCopy(_prevFrameBgra, 0, prevDst, 0, need);
            else
                Buffer.BlockCopy(_frameBgra, 0, prevDst, 0, need);

            if (_isPaused || _fastForwardActive || !_isRunning)
            {
                progress = 0f;
            }
            else
            {
                long now = Stopwatch.GetTimestamp();
                long period = Math.Max(1L, _framePeriodTicks);
                progress = Math.Clamp((float)((now - _lastFrameTicks) / (double)period), 0f, 1f);
            }
            return true;
        }
    }

    private unsafe void EmulationLoop()
    {
        var sw = Stopwatch.StartNew();
        double nextFrameDueSec = sw.Elapsed.TotalSeconds;
        long fpsSampleStart = sw.ElapsedTicks;
        int fpsSampleFrames = 0;
        int bkrTick = 0;

        while (!_stopRequested)
        {
            XInputRawState rawP1 = _gamepad.PollRawState(0);
            ProcessXInputHotkeys(rawP1, _isPaused);

            if (_isPaused)
            {
                Thread.Sleep(16);
                nextFrameDueSec = sw.Elapsed.TotalSeconds;
                continue;
            }

            bool rewindHeld = (_keyboardRewindHeld || _gamepadRewindHeld || _pointerRewindHeld || _rewindToggleActive) && _rewindEnabled && !_hardcoreMode;
            if (rewindHeld)
            {
                if (!_wasRewinding)
                {
                    _wasRewinding = true;
                    _rewindStepAccum = 0f;
                    _audioOut.ResetQueue();
                }

                double rwStartMs = sw.Elapsed.TotalMilliseconds;
                int rwAvailNow = 0;
                bool rewound = false;
                float m = Math.Clamp(_rewindSpeedMultiplier, 0.5f, 4.0f);
                float rwRate = m <= 0.55f ? 0.10f : m <= 1.05f ? 0.25f : m <= 1.55f ? 0.50f : m <= 2.05f ? 1.00f : m <= 3.05f ? 2.00f : 3.50f;
                _rewindStepAccum += rwRate / Math.Max(1, _rewindInterval);
                lock (_coreLock)
                {
                    if (_ctx == nint.Zero || _stopRequested) break;
                    while (_rewindStepAccum >= 1.0f &&
                           NativeSaturnInterop.storm_saturn_rewind_available_frames(_ctx) > 0)
                    {
                        _rewindStepAccum -= 1.0f;
                        if (NativeSaturnInterop.storm_saturn_rewind_step(_ctx) == 0)
                        {
                            CopyFrameLocked();
                            rewound = true;
                        }
                        else
                        {
                            break;
                        }
                    }
                    rwAvailNow = NativeSaturnInterop.storm_saturn_rewind_available_frames(_ctx);
                }

                bool anyExplicitHold = _keyboardRewindHeld || _gamepadRewindHeld || _pointerRewindHeld;
                if (_rewindToggleActive && !anyExplicitHold && rwAvailNow <= 0)
                {
                    _rewindToggleActive = false;
                    _wasRewinding = false;
                    _rewindStepAccum = 0f;
                    _audioOut.ResetQueue();
                }

                _lastFrameMs = sw.Elapsed.TotalMilliseconds - rwStartMs;
                FrameCompleted?.Invoke(new SaturnFrameMetrics(
                    _frameWidth,
                    _frameHeight,
                    _targetFps,
                    _aspectRatio,
                    rewound ? _targetFps : 0.0,
                    _lastFrameMs,
                    rwAvailNow,
                    _activeCoreName,
                    _discIndex,
                    _discCount));

                double rwPeriod = 1.0 / Math.Clamp(_targetFps, 30.0, 120.0);
                nextFrameDueSec += rwPeriod;
                double rwNow = sw.Elapsed.TotalSeconds;
                if (rwNow - nextFrameDueSec > 0.1) nextFrameDueSec = rwNow;
                while (true)
                {
                    double rem = nextFrameDueSec - sw.Elapsed.TotalSeconds;
                    if (rem <= 0 || _stopRequested) break;
                    if (rem > 0.0010) Thread.Sleep(1);
                    else if (rem > 0.00025) Thread.Yield();
                    else Thread.SpinWait(20);
                }
                continue;
            }
            else if (_wasRewinding)
            {
                _wasRewinding = false;
                _rewindStepAccum = 0f;
                _audioOut.ResetQueue();
            }

            double frameStartMs = sw.Elapsed.TotalMilliseconds;
            uint gp1 = XInputGamepadService.MapRawToSaturnPad(in rawP1, _activePadP1, out short ax1, out short ay1, out ushort lt1, out ushort rt1, _gamepadDeadzonePct);
            uint gp2 = _gamepad.PollSaturnPad(1, _activePadP2, out short ax2, out short ay2, out ushort lt2, out ushort rt2, out _, _gamepadDeadzonePct);

            float effSpeed = (_gamepadFastForwardHeld || _pointerFastForwardHeld) ? Math.Max(_fastForwardMult, 2.0f) : _speedMultiplier;
            if (_hardcoreMode && effSpeed < 1.0f) effSpeed = 1.0f;
            bool effFf = effSpeed > 1.01f;
            int steps = effFf ? Math.Clamp((int)Math.Round(effSpeed), 2, 8) : 1;
            int executedSteps = 0;
            int rwAvail = 0;

            bool submitAudio = effSpeed >= 0.99f && effSpeed <= 1.5f;
            int pendingAudioFrames = 0;
            string? bkrPath = null;
            byte[]? bkrSnapshot = null;

            lock (_coreLock)
            {
                if (_ctx == nint.Zero || _stopRequested) break;

                bool swapped = _swapPlayerPorts;
                uint port0Gp = swapped ? gp2 : gp1;
                uint port1Gp = swapped ? gp1 : gp2;
                NativeSaturnInterop.storm_saturn_set_keys(_ctx, 0, _keyboardMask | _overlayMask | port0Gp);
                NativeSaturnInterop.storm_saturn_set_keys(_ctx, 1, port1Gp);

                short effAx0 = swapped ? ax2 : (Math.Abs((int)ax1) > Math.Abs((int)_touchAnalogX) ? ax1 : _touchAnalogX);
                short effAy0 = swapped ? ay2 : (Math.Abs((int)ay1) > Math.Abs((int)_touchAnalogY) ? ay1 : _touchAnalogY);
                ushort effLt0 = swapped ? lt2 : lt1;
                ushort effRt0 = swapped ? rt2 : rt1;
                short effAx1 = swapped ? ax1 : ax2;
                short effAy1 = swapped ? ay1 : ay2;
                ushort effLt1 = swapped ? lt1 : lt2;
                ushort effRt1 = swapped ? rt1 : rt2;

                NativeSaturnInterop.storm_saturn_set_analog(_ctx, 0, effAx0, effAy0, effLt0, effRt0);
                NativeSaturnInterop.storm_saturn_set_analog(_ctx, 1, effAx1, effAy1, effLt1, effRt1);

                if (NativeSaturnInterop.HasRunFramesApi)
                {
                    int rc = NativeSaturnInterop.storm_saturn_run_frames(_ctx, steps, steps > 1 ? 1 : 0);
                    executedSteps = rc > 0 ? rc : (rc == NativeSaturnInterop.StormOk ? steps : 0);
                }
                else
                {
                    for (int s = 0; s < steps; s++)
                    {
                        if (NativeSaturnInterop.storm_saturn_run_frame(_ctx) == NativeSaturnInterop.StormOk)
                        {
                            executedSteps++;
                        }
                    }
                }

                // Drain audio samples under _coreLock into local buffer; submit to WinMM outside lock.
                fixed (short* pPtr = _audioPending)
                fixed (short* sPtr = _audioScratch)
                {
                    while (true)
                    {
                        int remaining = (_audioPending.Length / 2) - pendingAudioFrames;
                        if (submitAudio && remaining > 0)
                        {
                            int want = Math.Min(8192, remaining);
                            int got = NativeSaturnInterop.storm_saturn_read_audio(_ctx, pPtr + (pendingAudioFrames * 2), want);
                            if (got <= 0) break;
                            pendingAudioFrames += got;
                            if (got < want) break;
                        }
                        else
                        {
                            int got = NativeSaturnInterop.storm_saturn_read_audio(_ctx, sPtr, 8192);
                            if (got < 8192) break;
                        }
                    }
                }

                RefreshVideoInfoLocked();
                CopyFrameLocked();
                rwAvail = NativeSaturnInterop.storm_saturn_rewind_available_frames(_ctx);

                bkrTick++;
                if (bkrTick >= 240)
                {
                    bkrTick = 0;
                    if (!TrySnapshotBackupRamLocked(out bkrPath, out bkrSnapshot))
                    {
                        FlushBackupRamLocked();
                    }
                }
            }

            if (pendingAudioFrames > 0)
            {
                int offset = 0;
                while (offset < pendingAudioFrames)
                {
                    int chunk = Math.Min(8192, pendingAudioFrames - offset);
                    _audioOut.SubmitSamples(_audioPending.AsSpan(offset * 2, chunk * 2), chunk);
                    offset += chunk;
                }
            }

            if (bkrSnapshot != null && !string.IsNullOrWhiteSpace(bkrPath))
            {
                QueueBackupRamWrite(bkrPath, bkrSnapshot);
            }

            fpsSampleFrames += executedSteps > 0 ? executedSteps : 1;
            _lastFrameMs = sw.Elapsed.TotalMilliseconds - frameStartMs;
            double win = (double)(sw.ElapsedTicks - fpsSampleStart) / Stopwatch.Frequency;
            if (win >= 0.5)
            {
                _measuredFps = fpsSampleFrames / win;
                fpsSampleFrames = 0;
                fpsSampleStart = sw.ElapsedTicks;
            }

            FrameCompleted?.Invoke(new SaturnFrameMetrics(
                _frameWidth,
                _frameHeight,
                _targetFps,
                _aspectRatio,
                _measuredFps,
                _lastFrameMs,
                rwAvail,
                _activeCoreName,
                _discIndex,
                _discCount));

            double basePeriod = 1.0 / Math.Clamp(_targetFps, 30.0, 120.0);
            double period = effSpeed < 0.99f ? basePeriod / Math.Clamp(effSpeed, 0.25f, 1.0f) : basePeriod;
            nextFrameDueSec += period;
            double now = sw.Elapsed.TotalSeconds;
            if (now - nextFrameDueSec > 0.1) nextFrameDueSec = now;

            while (true)
            {
                double rem = nextFrameDueSec - sw.Elapsed.TotalSeconds;
                if (rem <= 0 || _stopRequested) break;
                if (rem > 0.0010) Thread.Sleep(1);
                else if (rem > 0.00025) Thread.Yield();
                else Thread.SpinWait(20);
            }
        }
    }

    private unsafe void RefreshVideoInfoLocked()
    {
        if (_ctx == nint.Zero || !NativeSaturnInterop.IsAvailable) return;
        int w = 320, h = 224;
        float fps = 59.94f, aspect = 4f / 3f;
        if (NativeSaturnInterop.storm_saturn_get_video_info(_ctx, &w, &h, &fps, &aspect) == 0 && w > 0 && h > 0)
        {
            lock (_frameLock)
            {
                _frameWidth = w;
                _frameHeight = h;
                if (fps > 20f && fps < 120f)
                {
                    _targetFps = fps;
                    _framePeriodTicks = (long)Math.Round(Stopwatch.Frequency / fps);
                }
                if (aspect > 0.5f && aspect < 3.0f) _aspectRatio = aspect;
            }
        }
    }

    private unsafe void CopyFrameLocked()
    {
        if (_ctx == nint.Zero || !NativeSaturnInterop.IsAvailable) return;
        lock (_frameLock)
        {
            int w = Math.Max(64, _frameWidth);
            int h = Math.Max(64, _frameHeight);
            int need = w * h * 4;
            bool sizeChanged = _frameBgra.Length != need || _prevFrameBgra.Length != need;
            if (_frameBgra.Length != need) _frameBgra = new byte[need];
            if (_prevFrameBgra.Length != need) _prevFrameBgra = new byte[need];

            bool initPrev = _frameSeq == 0 || sizeChanged;
            if (!initPrev)
            {
                (_prevFrameBgra, _frameBgra) = (_frameBgra, _prevFrameBgra);
            }
            fixed (byte* p = _frameBgra)
            {
                NativeSaturnInterop.storm_saturn_copy_frame(_ctx, (uint*)p, w, (int)SaturnPixelFormat.Bgra8888);
            }
            if (initPrev)
            {
                Buffer.BlockCopy(_frameBgra, 0, _prevFrameBgra, 0, need);
            }
            _frameSeq++;
            _lastFrameTicks = Stopwatch.GetTimestamp();
        }
    }

    private unsafe bool TrySnapshotBackupRamLocked(out string? path, out byte[]? snapshot)
    {
        path = null;
        snapshot = null;
        if (_ctx == nint.Zero || string.IsNullOrWhiteSpace(_activeBackupRamPath) || !NativeSaturnInterop.IsAvailable)
            return true;

        nuint got;
        fixed (byte* ptr = _backupRamScratch)
        {
            got = NativeSaturnInterop.storm_saturn_read_memory(_ctx, StormMemBackupRam, 0, ptr, (nuint)_backupRamScratch.Length);
        }
        if (got == 0) return true;
        if (got >= (nuint)_backupRamScratch.Length) return false;

        int len = (int)got;
        var span = _backupRamScratch.AsSpan(0, len);
        if (_lastFlushedBackupRam != null && _lastFlushedBackupRam.Length == len && span.SequenceEqual(_lastFlushedBackupRam))
        {
            return true;
        }

        byte[] copy = span.ToArray();
        if (_lastFlushedBackupRam == null || _lastFlushedBackupRam.Length != len)
        {
            _lastFlushedBackupRam = new byte[len];
        }
        Buffer.BlockCopy(copy, 0, _lastFlushedBackupRam, 0, len);
        path = _activeBackupRamPath;
        snapshot = copy;
        return true;
    }

    private void QueueBackupRamWrite(string path, byte[] snapshot)
    {
        long seq = Interlocked.Increment(ref _backupWriteSeq);
        _ = Task.Run(() =>
        {
            lock (_backupIoLock)
            {
                if (seq < _lastWrittenBackupSeq) return;
                _lastWrittenBackupSeq = seq;
                try
                {
                    Directory.CreateDirectory(SaturnPaths.SavesDirectory);
                    string tmp = path + ".tmp";
                    File.WriteAllBytes(tmp, snapshot);
                    File.Move(tmp, path, overwrite: true);
                }
                catch
                {
                    try { File.WriteAllBytes(path, snapshot); } catch { }
                }
            }
        });
    }

    private void FlushBackupRamLocked()
    {
        if (_ctx == nint.Zero || string.IsNullOrWhiteSpace(_activeBackupRamPath) || !NativeSaturnInterop.IsAvailable) return;
        long seq = Interlocked.Increment(ref _backupWriteSeq);
        lock (_backupIoLock)
        {
            _lastWrittenBackupSeq = seq;
            try
            {
                Directory.CreateDirectory(SaturnPaths.SavesDirectory);
                NativeSaturnInterop.storm_saturn_save_backup_ram(_ctx, _activeBackupRamPath);
            }
            catch { }
        }
    }

    private void StartRaPingTimer()
    {
        StopRaPingTimer();
        _raPingTimer = new Timer(_ => _ = SendRaPingAsync(), null, TimeSpan.FromSeconds(15), TimeSpan.FromMinutes(2));
    }

    private void StopRaPingTimer()
    {
        _raPingTimer?.Dispose();
        _raPingTimer = null;
    }

    private async Task SendRaPingAsync()
    {
        if (!_isRunning || _ctx == nint.Zero || _raService == null) return;
        RaGameSessionInfo? session;
        string gameHash;
        lock (_raStateLock)
        {
            session = _activeRaSession;
            gameHash = _activeGameHash;
        }
        if (session == null) return;

        string rp = string.Empty;
        if (_raService.IsRichPresenceEnabled)
        {
            lock (_coreLock) rp = NativeSaturnInterop.GetRichPresence(_ctx);
            if (!string.Equals(_currentRichPresence, rp, StringComparison.Ordinal))
            {
                _currentRichPresence = rp;
                RaRichPresenceUpdated?.Invoke(rp);
            }
        }
        await _raService.SendPingAsync(session.GameId, gameHash, rp, _hardcoreMode).ConfigureAwait(false);
    }

    public void Dispose()
    {
        Stop();
        _audioOut.Dispose();
        if (_ctx != nint.Zero && NativeSaturnInterop.IsAvailable)
        {
            NativeSaturnInterop.storm_saturn_destroy(_ctx);
            _ctx = nint.Zero;
        }
    }
}
