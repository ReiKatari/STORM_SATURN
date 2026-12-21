// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Runtime.InteropServices;

namespace StormSaturn.Core.Audio;

/// <summary>
/// Win32 Multimedia (winmm.dll) waveOut stereo PCM audio streamer with timeBeginPeriod(1),
/// >= 8192-frame ring buffer, dynamic sample rate reconfiguration, and fast-forward flush.
/// </summary>
public sealed unsafe partial class WinMmAudioOutput : IDisposable
{
    private const int Channels = 2;
    private const int BitsPerSample = 16;
    private const int PoolCount = 8;
    private const int MaxFramesPerBuffer = 16384; // >= 8192 frames per buffer slot
    private const uint WHDR_DONE = 0x00000001;
    private const uint WHDR_PREPARED = 0x00000002;
    private const uint CALLBACK_NULL = 0x00000000;

    [StructLayout(LayoutKind.Sequential, Pack = 1)]
    private struct WAVEFORMATEX
    {
        public ushort wFormatTag;
        public ushort nChannels;
        public uint nSamplesPerSec;
        public uint nAvgBytesPerSec;
        public ushort nBlockAlign;
        public ushort wBitsPerSample;
        public ushort cbSize;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct WAVEHDR
    {
        public nint lpData;
        public uint dwBufferLength;
        public uint dwBytesRecorded;
        public nuint dwUser;
        public uint dwFlags;
        public uint dwLoops;
        public nint lpNext;
        public nuint reserved;
    }

    [LibraryImport("winmm.dll")]
    private static partial uint waveOutOpen(
        out nint phwo,
        uint uDeviceID,
        WAVEFORMATEX* pwfx,
        nuint dwCallback,
        nuint dwInstance,
        uint fdwOpen);

    [LibraryImport("winmm.dll")]
    private static partial uint waveOutPrepareHeader(nint hwo, WAVEHDR* pwh, uint cbwh);

    [LibraryImport("winmm.dll")]
    private static partial uint waveOutUnprepareHeader(nint hwo, WAVEHDR* pwh, uint cbwh);

    [LibraryImport("winmm.dll")]
    private static partial uint waveOutWrite(nint hwo, WAVEHDR* pwh, uint cbwh);

    [LibraryImport("winmm.dll")]
    private static partial uint waveOutReset(nint hwo);

    [LibraryImport("winmm.dll")]
    private static partial uint waveOutClose(nint hwo);

    [LibraryImport("winmm.dll")]
    private static partial uint timeBeginPeriod(uint uPeriod);

    [LibraryImport("winmm.dll")]
    private static partial uint timeEndPeriod(uint uPeriod);

    private readonly object _lock = new();
    private nint _hWaveOut;
    private int _sampleRate = 48000;
    private readonly nint[] _headers = new nint[PoolCount];
    private readonly nint[] _pcmBuffers = new nint[PoolCount];
    private readonly bool[] _inFlight = new bool[PoolCount];
    private int _nextSlot;
    private bool _timerPeriodActive;
    private bool _disposed;
    private long _backpressureWaits;
    private long _droppedBuffers;
    private readonly StormStereoPanoramaDsp _stereoPanorama = new();

    public bool IsMuted { get; set; }
    public float Volume { get; set; } = 1.0f;
    public int StereoPanoramaLevel { get; set; }
    public int SampleRate => _sampleRate;
    public bool IsOpened => _hWaveOut != nint.Zero;
    public long BackpressureWaits => Interlocked.Read(ref _backpressureWaits);
    public long DroppedBuffers => Interlocked.Read(ref _droppedBuffers);

    public WinMmAudioOutput(int initialSampleRate = 48000)
    {
        _sampleRate = Math.Clamp(initialSampleRate, 22050, 96000);
        if (!OperatingSystem.IsWindows()) return;
        OpenDeviceLocked(_sampleRate);
    }

    public void EnsureSampleRate(int sampleRate)
    {
        int clamped = Math.Clamp(sampleRate, 22050, 96000);
        if (!OperatingSystem.IsWindows() || _disposed) return;
        lock (_lock)
        {
            if (_hWaveOut != nint.Zero && _sampleRate == clamped) return;
            CloseDeviceLocked();
            _sampleRate = clamped;
            _stereoPanorama.SetSampleRate(_sampleRate);
            OpenDeviceLocked(_sampleRate);
        }
    }

    private void OpenDeviceLocked(int sampleRate)
    {
        try
        {
            var fmt = new WAVEFORMATEX
            {
                wFormatTag = 1,
                nChannels = Channels,
                nSamplesPerSec = (uint)sampleRate,
                nBlockAlign = (ushort)(Channels * (BitsPerSample / 8)),
                nAvgBytesPerSec = (uint)(sampleRate * Channels * (BitsPerSample / 8)),
                wBitsPerSample = BitsPerSample,
                cbSize = 0
            };

            uint rc = waveOutOpen(out _hWaveOut, 0xFFFFFFFFu, &fmt, 0, 0, CALLBACK_NULL);
            if (rc != 0 || _hWaveOut == nint.Zero)
            {
                _hWaveOut = nint.Zero;
                return;
            }

            nuint bufBytes = (nuint)(MaxFramesPerBuffer * Channels * sizeof(short));
            for (int i = 0; i < PoolCount; i++)
            {
                if (_pcmBuffers[i] == nint.Zero)
                    _pcmBuffers[i] = (nint)NativeMemory.Alloc(bufBytes);
                if (_headers[i] == nint.Zero)
                    _headers[i] = (nint)NativeMemory.AllocZeroed((nuint)sizeof(WAVEHDR));

                var hdr = (WAVEHDR*)_headers[i];
                hdr->lpData = _pcmBuffers[i];
                hdr->dwBufferLength = (uint)bufBytes;
                hdr->dwFlags = 0;
                _inFlight[i] = false;
            }
            _stereoPanorama.SetSampleRate(sampleRate);
            BeginHighResTimer();
        }
        catch
        {
            CloseDeviceLocked();
        }
    }

    public void BeginHighResTimer()
    {
        if (!OperatingSystem.IsWindows() || _disposed) return;
        lock (_lock)
        {
            if (_timerPeriodActive || _disposed) return;
            try
            {
                if (timeBeginPeriod(1) == 0)
                {
                    _timerPeriodActive = true;
                }
            }
            catch
            {
            }
        }
    }

    public void EndHighResTimer()
    {
        if (!OperatingSystem.IsWindows()) return;
        lock (_lock)
        {
            if (!_timerPeriodActive) return;
            try
            {
                timeEndPeriod(1);
            }
            catch
            {
            }
            _timerPeriodActive = false;
        }
    }

    public float GetQueueFillRatio()
    {
        if (_hWaveOut == nint.Zero || _disposed) return 0.5f;
        lock (_lock)
        {
            int active = 0;
            for (int i = 0; i < PoolCount; i++)
            {
                if (_inFlight[i] && _headers[i] != nint.Zero)
                {
                    var h = (WAVEHDR*)_headers[i];
                    if ((h->dwFlags & WHDR_DONE) != 0)
                    {
                        waveOutUnprepareHeader(_hWaveOut, h, (uint)sizeof(WAVEHDR));
                        _inFlight[i] = false;
                    }
                    else
                    {
                        active++;
                    }
                }
            }
            return (float)active / PoolCount;
        }
    }

    public void SubmitSamples(ReadOnlySpan<short> interleavedStereo, int frameCount)
    {
        if (!OperatingSystem.IsWindows() || _hWaveOut == nint.Zero || _disposed || frameCount <= 0) return;

        int frames = Math.Min(frameCount, MaxFramesPerBuffer);
        int sampleCount = frames * Channels;
        if (interleavedStereo.Length < sampleCount) return;

        int chosen = -1;
        for (int waitAttempt = 0; waitAttempt < 24; waitAttempt++)
        {
            int activeCount = 0;
            lock (_lock)
            {
                if (_hWaveOut == nint.Zero || _disposed) return;

                ReclaimCompletedHeadersLocked();

                for (int i = 0; i < PoolCount; i++)
                {
                    if (_inFlight[i]) activeCount++;
                }

                for (int step = 0; step < PoolCount; step++)
                {
                    int idx = (_nextSlot + step) % PoolCount;
                    if (!_inFlight[idx])
                    {
                        chosen = idx;
                        _nextSlot = (idx + 1) % PoolCount;
                        break;
                    }
                }

                if (chosen >= 0)
                {
                    WriteAndSubmitSlotLocked(chosen, interleavedStereo, sampleCount);
                    return;
                }
            }

            // Skip backpressure Thread.Sleep when queue is >75% full so audio never stalls video frame cadence.
            if (activeCount * 4 > PoolCount * 3)
            {
                Interlocked.Increment(ref _droppedBuffers);
                return;
            }

            Interlocked.Increment(ref _backpressureWaits);
            Thread.Sleep(1);
        }

        Interlocked.Increment(ref _droppedBuffers);
    }

    private void ReclaimCompletedHeadersLocked()
    {
        for (int i = 0; i < PoolCount; i++)
        {
            if (_inFlight[i] && _headers[i] != nint.Zero)
            {
                var h = (WAVEHDR*)_headers[i];
                if ((h->dwFlags & WHDR_DONE) != 0)
                {
                    waveOutUnprepareHeader(_hWaveOut, h, (uint)sizeof(WAVEHDR));
                    _inFlight[i] = false;
                }
            }
        }
    }

    private void WriteAndSubmitSlotLocked(int chosen, ReadOnlySpan<short> interleavedStereo, int sampleCount)
    {
        var hdr = (WAVEHDR*)_headers[chosen];
        var dst = new Span<short>((void*)_pcmBuffers[chosen], sampleCount);

        if (IsMuted || Volume <= 0.001f)
        {
            dst.Clear();
        }
        else if (Math.Abs(Volume - 1.0f) < 0.01f)
        {
            interleavedStereo[..sampleCount].CopyTo(dst);
        }
        else
        {
            float vol = Math.Clamp(Volume, 0f, 2f);
            var src = interleavedStereo[..sampleCount];
            for (int i = 0; i < sampleCount; i++)
            {
                int scaled = (int)MathF.Round(src[i] * vol);
                dst[i] = (short)Math.Clamp(scaled, short.MinValue, short.MaxValue);
            }
        }

        int panoLevel = Math.Clamp(StereoPanoramaLevel, 0, 12);
        if (!IsMuted && Volume > 0.001f && panoLevel > 0)
        {
            _stereoPanorama.ApplyInterleavedS16(dst, sampleCount / Channels, panoLevel, _sampleRate, true);
        }

        hdr->lpData = _pcmBuffers[chosen];
        hdr->dwBufferLength = (uint)(sampleCount * sizeof(short));
        hdr->dwFlags = 0;

        if (waveOutPrepareHeader(_hWaveOut, hdr, (uint)sizeof(WAVEHDR)) == 0)
        {
            if (waveOutWrite(_hWaveOut, hdr, (uint)sizeof(WAVEHDR)) == 0)
            {
                _inFlight[chosen] = true;
            }
            else
            {
                waveOutUnprepareHeader(_hWaveOut, hdr, (uint)sizeof(WAVEHDR));
            }
        }
    }

    public void ResetQueue()
    {
        if (!OperatingSystem.IsWindows() || _hWaveOut == nint.Zero) return;
        lock (_lock)
        {
            _stereoPanorama.Reset();
            if (_hWaveOut == nint.Zero) return;
            waveOutReset(_hWaveOut);
            for (int i = 0; i < PoolCount; i++)
            {
                if (_inFlight[i] && _headers[i] != nint.Zero)
                {
                    var hdr = (WAVEHDR*)_headers[i];
                    if ((hdr->dwFlags & WHDR_PREPARED) != 0)
                    {
                        waveOutUnprepareHeader(_hWaveOut, hdr, (uint)sizeof(WAVEHDR));
                    }
                    _inFlight[i] = false;
                }
            }
        }
    }

    private void CloseDeviceLocked()
    {
        if (_hWaveOut != nint.Zero)
        {
            try
            {
                waveOutReset(_hWaveOut);
                for (int i = 0; i < PoolCount; i++)
                {
                    if (_headers[i] != nint.Zero)
                    {
                        var hdr = (WAVEHDR*)_headers[i];
                        if ((hdr->dwFlags & WHDR_PREPARED) != 0)
                        {
                            waveOutUnprepareHeader(_hWaveOut, hdr, (uint)sizeof(WAVEHDR));
                        }
                    }
                    _inFlight[i] = false;
                }
                waveOutClose(_hWaveOut);
            }
            catch
            {
            }
            _hWaveOut = nint.Zero;
        }
    }

    private void CloseResources()
    {
        EndHighResTimer();
        lock (_lock)
        {
            CloseDeviceLocked();
            for (int i = 0; i < PoolCount; i++)
            {
                _inFlight[i] = false;
                if (_headers[i] != nint.Zero)
                {
                    NativeMemory.Free((void*)_headers[i]);
                    _headers[i] = nint.Zero;
                }
                if (_pcmBuffers[i] != nint.Zero)
                {
                    NativeMemory.Free((void*)_pcmBuffers[i]);
                    _pcmBuffers[i] = nint.Zero;
                }
            }
        }
    }

    public void Dispose()
    {
        if (_disposed) return;
        _disposed = true;
        CloseResources();
    }
}
