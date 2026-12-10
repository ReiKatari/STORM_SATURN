// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Buffers.Binary;
using System.Net.Http;
using System.Runtime.CompilerServices;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using StormSaturn.Core.Native;

namespace StormSaturn.Core.Subsystems;

public enum SaturnNetplayModeOption
{
    Local = 0,
    Lan = 1,
    Internet = 2,
    LocalOverInternet = 3,
}

public readonly record struct RelayPacket(
    uint Frame,
    ushort Channel,
    byte PlayerSlot,
    byte Flags,
    byte[] Payload
);

public sealed record SgwNetplayRoomInfo(
    string RoomCode,
    string Emulator,
    string Mode,
    string GameTitle,
    string HostPeerId,
    int PlayerCount,
    int MaxPlayers
);

public sealed record SgwPulledPacket(
    long Seq,
    string SenderPeerId,
    RelayPacket Packet,
    long TimestampMs
);

public sealed class StormInternetRelayClient : IDisposable
{
    public const string DefaultEndpoint = "https://stormgamesworld.ru/api/emulator/netplay";
    public const string DefaultEmulator = "STORM SATURN";
    public const ushort ChannelPadInput = 0;
    public const ushort ChannelLinkByte = 1;
    public const ushort ChannelLinkBlock = 2;
    public const ushort ChannelPing = 3;
    public const ushort ChannelPong = 4;
    public const ushort ChannelStateSync = 5;

    private const byte WireMagic0 = 0x53; // 'S'
    private const byte WireMagic1 = 0x4D; // 'M'
    private const int HeaderSize = 10;
    private const string RoomAlphabet = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";

    private static readonly HttpClient s_defaultHttp = new() { Timeout = TimeSpan.FromSeconds(15) };
    private static readonly object s_activeCallbackLock = new();
    private static StormInternetRelayClient? s_activeRelayForCallback;

    private readonly string _endpointUrl;
    private readonly string _emulatorName;
    private readonly Func<string, string, CancellationToken, Task<string>> _postJson;

    private long _seqCounter;
    private long _lastPulledSeq;
    private CancellationTokenSource? _pumpCts;
    private Task? _pumpTask;
    private nint _nativeContext;
    private bool _isHost;

    public string ActiveRoomCode { get; private set; } = string.Empty;
    public string ActivePeerId { get; private set; } = string.Empty;
    public bool IsHostSession => _isHost;
    public SaturnNetplayModeOption ActiveMode { get; private set; } = SaturnNetplayModeOption.Local;

    public event Action<SgwPulledPacket>? RemotePacketReceived;

    public StormInternetRelayClient(
        string endpointUrl = DefaultEndpoint,
        string emulatorName = DefaultEmulator,
        Func<string, string, CancellationToken, Task<string>>? postJson = null)
    {
        _endpointUrl = string.IsNullOrWhiteSpace(endpointUrl) ? DefaultEndpoint : endpointUrl.Trim();
        _emulatorName = string.IsNullOrWhiteSpace(emulatorName) ? DefaultEmulator : emulatorName.Trim();
        _postJson = postJson ?? DefaultPostJsonAsync;
    }

    public static StormNetplayMode ToNativeMode(SaturnNetplayModeOption option, bool isHost) => option switch
    {
        SaturnNetplayModeOption.Local => StormNetplayMode.Local,
        SaturnNetplayModeOption.Lan => isHost ? StormNetplayMode.LanHost : StormNetplayMode.LanClient,
        SaturnNetplayModeOption.Internet => isHost ? StormNetplayMode.InternetHost : StormNetplayMode.InternetClient,
        SaturnNetplayModeOption.LocalOverInternet => isHost ? StormNetplayMode.LocalNetHost : StormNetplayMode.LocalNetClient,
        _ => StormNetplayMode.None,
    };

    public static string? ToApiMode(SaturnNetplayModeOption option) => option switch
    {
        SaturnNetplayModeOption.Internet => "internet",
        SaturnNetplayModeOption.LocalOverInternet => "local_over_internet",
        _ => null,
    };

    public static string GenerateRoomCode(string prefix = "SAT")
    {
        Span<char> chars = stackalloc char[4];
        for (int i = 0; i < chars.Length; i++)
        {
            chars[i] = RoomAlphabet[RandomNumberGenerator.GetInt32(RoomAlphabet.Length)];
        }
        return $"{prefix}-{new string(chars)}";
    }

    public static string GeneratePeerId(string prefix = "satwin")
    {
        Span<char> chars = stackalloc char[8];
        for (int i = 0; i < chars.Length; i++)
        {
            chars[i] = RoomAlphabet[RandomNumberGenerator.GetInt32(RoomAlphabet.Length)];
        }
        return $"{prefix}-{new string(chars)}";
    }

    public static byte[] EncodePacket(RelayPacket packet)
    {
        byte[] payload = packet.Payload ?? [];
        int payloadLen = Math.Min(payload.Length, 60000);
        byte[] buf = new byte[HeaderSize + payloadLen];
        buf[0] = WireMagic0;
        buf[1] = WireMagic1;
        buf[2] = packet.PlayerSlot;
        buf[3] = packet.Flags;
        BinaryPrimitives.WriteUInt16LittleEndian(buf.AsSpan(4, 2), packet.Channel);
        BinaryPrimitives.WriteUInt32LittleEndian(buf.AsSpan(6, 4), packet.Frame);
        if (payloadLen > 0)
        {
            Buffer.BlockCopy(payload, 0, buf, HeaderSize, payloadLen);
        }
        return buf;
    }

    public static bool TryDecodePacket(ReadOnlySpan<byte> bytes, out RelayPacket packet)
    {
        packet = default;
        if (bytes.Length < HeaderSize || bytes[0] != WireMagic0 || bytes[1] != WireMagic1)
        {
            return false;
        }
        byte slot = bytes[2];
        byte flags = bytes[3];
        ushort channel = BinaryPrimitives.ReadUInt16LittleEndian(bytes.Slice(4, 2));
        uint frame = BinaryPrimitives.ReadUInt32LittleEndian(bytes.Slice(6, 4));
        byte[] payload = bytes.Slice(HeaderSize).ToArray();
        packet = new RelayPacket(frame, channel, slot, flags, payload);
        return true;
    }

    public static string EncodePacketToBase64(RelayPacket packet) => Convert.ToBase64String(EncodePacket(packet));

    public static bool TryDecodePacketFromBase64(string base64Text, out RelayPacket packet)
    {
        packet = default;
        if (string.IsNullOrWhiteSpace(base64Text)) return false;
        try
        {
            byte[] raw = Convert.FromBase64String(base64Text.Trim());
            return TryDecodePacket(raw, out packet);
        }
        catch
        {
            return false;
        }
    }

    public async Task<bool> CreateRoomAsync(
        SaturnNetplayModeOption mode,
        string roomCode,
        string gameTitle,
        int maxPlayers,
        string hostPeerId,
        CancellationToken ct = default)
    {
        string? apiMode = ToApiMode(mode);
        if (apiMode == null) return false;
        var json = new JsonObject
        {
            ["action"] = "CREATE_ROOM",
            ["emulator"] = _emulatorName,
            ["mode"] = apiMode,
            ["roomCode"] = roomCode,
            ["gameTitle"] = gameTitle,
            ["maxPlayers"] = Math.Clamp(maxPlayers, 2, 8),
            ["hostPeerId"] = hostPeerId,
        };
        using var doc = await PostObjectAsync(json, ct).ConfigureAwait(false);
        if (doc == null || !IsOk(doc.RootElement)) return false;
        ActiveRoomCode = roomCode;
        ActivePeerId = hostPeerId;
        _isHost = true;
        ActiveMode = mode;
        Interlocked.Exchange(ref _seqCounter, 0);
        Interlocked.Exchange(ref _lastPulledSeq, 0);
        return true;
    }

    public async Task<List<SgwNetplayRoomInfo>> ListRoomsAsync(SaturnNetplayModeOption? modeFilter = null, CancellationToken ct = default)
    {
        var json = new JsonObject
        {
            ["action"] = "LIST_ROOMS",
            ["emulator"] = _emulatorName,
        };
        if (modeFilter is { } mf && ToApiMode(mf) is { } apiMode)
        {
            json["mode"] = apiMode;
        }
        using var doc = await PostObjectAsync(json, ct).ConfigureAwait(false);
        var list = new List<SgwNetplayRoomInfo>();
        if (doc == null || !doc.RootElement.TryGetProperty("rooms", out var roomsEl) || roomsEl.ValueKind != JsonValueKind.Array)
        {
            return list;
        }
        foreach (var item in roomsEl.EnumerateArray())
        {
            if (item.ValueKind != JsonValueKind.Object) continue;
            string code = ReadStr(item, "roomCode", "room_code");
            if (string.IsNullOrWhiteSpace(code)) continue;
            list.Add(new SgwNetplayRoomInfo(
                code,
                ReadStr(item, "emulator").NullIfEmpty() ?? _emulatorName,
                ReadStr(item, "mode").NullIfEmpty() ?? "internet",
                ReadStr(item, "gameTitle", "game_title"),
                ReadStr(item, "hostPeerId", "host_peer_id"),
                ReadInt(item, "playerCount", "player_count") ?? 1,
                ReadInt(item, "maxPlayers", "max_players") ?? 2));
        }
        return list;
    }

    public async Task<bool> JoinRoomAsync(
        string roomCode,
        string guestPeerId,
        SaturnNetplayModeOption mode = SaturnNetplayModeOption.Internet,
        CancellationToken ct = default)
    {
        var json = new JsonObject
        {
            ["action"] = "JOIN_ROOM",
            ["roomCode"] = roomCode,
            ["guestPeerId"] = guestPeerId,
        };
        using var doc = await PostObjectAsync(json, ct).ConfigureAwait(false);
        if (doc == null || !IsOk(doc.RootElement)) return false;
        ActiveRoomCode = roomCode;
        ActivePeerId = guestPeerId;
        _isHost = false;
        ActiveMode = mode;
        Interlocked.Exchange(ref _seqCounter, 0);
        Interlocked.Exchange(ref _lastPulledSeq, 0);
        return true;
    }

    public async Task<bool> HeartbeatAsync(string? roomCode = null, string? peerId = null, CancellationToken ct = default)
    {
        string rc = roomCode ?? ActiveRoomCode;
        string pid = peerId ?? ActivePeerId;
        if (string.IsNullOrWhiteSpace(rc) || string.IsNullOrWhiteSpace(pid)) return false;
        var json = new JsonObject
        {
            ["action"] = "HEARTBEAT",
            ["roomCode"] = rc,
            ["peerId"] = pid,
        };
        using var doc = await PostObjectAsync(json, ct).ConfigureAwait(false);
        return doc != null && IsOk(doc.RootElement);
    }

    public async Task<bool> PushPacketAsync(
        RelayPacket packet,
        string? roomCode = null,
        string? senderPeerId = null,
        string? targetPeerId = null,
        CancellationToken ct = default)
    {
        string rc = roomCode ?? ActiveRoomCode;
        string sender = senderPeerId ?? ActivePeerId;
        if (string.IsNullOrWhiteSpace(rc) || string.IsNullOrWhiteSpace(sender)) return false;
        long seq = Interlocked.Increment(ref _seqCounter);
        var json = new JsonObject
        {
            ["action"] = "RELAY_PUSH",
            ["roomCode"] = rc,
            ["senderPeerId"] = sender,
            ["seq"] = seq,
            ["payload"] = EncodePacketToBase64(packet),
        };
        if (!string.IsNullOrWhiteSpace(targetPeerId))
        {
            json["targetPeerId"] = targetPeerId;
        }
        using var doc = await PostObjectAsync(json, ct).ConfigureAwait(false);
        return doc != null && IsOk(doc.RootElement);
    }

    public Task<bool> SendInputStateAsync(uint frame, byte playerSlot, uint padMask, CancellationToken ct = default)
    {
        byte[] payload = new byte[4];
        BinaryPrimitives.WriteUInt32LittleEndian(payload, padMask);
        return PushPacketAsync(new RelayPacket(frame, ChannelPadInput, playerSlot, 0, payload), ct: ct);
    }

    public async Task<List<SgwPulledPacket>> PullPacketsAsync(string? roomCode = null, string? peerId = null, CancellationToken ct = default)
    {
        string rc = roomCode ?? ActiveRoomCode;
        string pid = peerId ?? ActivePeerId;
        var list = new List<SgwPulledPacket>();
        if (string.IsNullOrWhiteSpace(rc) || string.IsNullOrWhiteSpace(pid)) return list;
        long after = Interlocked.Read(ref _lastPulledSeq);
        var json = new JsonObject
        {
            ["action"] = "RELAY_PULL",
            ["roomCode"] = rc,
            ["peerId"] = pid,
            ["afterSeq"] = after,
        };
        using var doc = await PostObjectAsync(json, ct).ConfigureAwait(false);
        if (doc == null) return list;
        if (doc.RootElement.TryGetProperty("ok", out var okEl) && okEl.ValueKind == JsonValueKind.False) return list;
        if (!doc.RootElement.TryGetProperty("packets", out var arr) || arr.ValueKind != JsonValueKind.Array) return list;
        long maxSeq = after;
        foreach (var el in arr.EnumerateArray())
        {
            if (el.ValueKind != JsonValueKind.Object) continue;
            if (!el.TryGetProperty("seq", out var seqEl) || !seqEl.TryGetInt64(out long seq)) continue;
            if (seq > maxSeq) maxSeq = seq;
            string sender = ReadStr(el, "senderPeerId", "sender_peer_id");
            if (string.Equals(sender, pid, StringComparison.Ordinal)) continue;
            string payloadB64 = ReadStr(el, "payload");
            if (!TryDecodePacketFromBase64(payloadB64, out var pkt)) continue;
            long ts = el.TryGetProperty("ts", out var tsEl) && tsEl.TryGetInt64(out long tsv) ? tsv : 0L;
            list.Add(new SgwPulledPacket(seq, sender, pkt, ts));
        }
        if (maxSeq > after)
        {
            Interlocked.Exchange(ref _lastPulledSeq, maxSeq);
        }
        return list;
    }

    public async Task<bool> CloseRoomAsync(string? roomCode = null, string? hostPeerId = null, CancellationToken ct = default)
    {
        string rc = roomCode ?? ActiveRoomCode;
        string host = hostPeerId ?? ActivePeerId;
        if (string.IsNullOrWhiteSpace(rc) || string.IsNullOrWhiteSpace(host)) return false;
        var json = new JsonObject
        {
            ["action"] = "CLOSE_ROOM",
            ["roomCode"] = rc,
            ["hostPeerId"] = host,
        };
        using var doc = await PostObjectAsync(json, ct).ConfigureAwait(false);
        return doc != null && IsOk(doc.RootElement);
    }

    public unsafe nint GetNativeRelaySendCallbackPointer()
    {
        lock (s_activeCallbackLock)
        {
            s_activeRelayForCallback = this;
        }
        delegate* unmanaged[Cdecl]<byte*, uint, ushort, byte, byte, byte*, ushort, nint, int> fn = &OnNativeRelaySendPacket;
        return (nint)fn;
    }

    [UnmanagedCallersOnly(CallConvs = [typeof(CallConvCdecl)])]
    private static unsafe int OnNativeRelaySendPacket(
        byte* roomCodePtr,
        uint frame,
        ushort channel,
        byte playerSlot,
        byte flags,
        byte* payloadPtr,
        ushort payloadLen,
        nint userData)
    {
        StormInternetRelayClient? client;
        lock (s_activeCallbackLock)
        {
            client = s_activeRelayForCallback;
        }
        if (client == null || string.IsNullOrWhiteSpace(client.ActiveRoomCode)) return 0;
        byte[] payload = payloadPtr != null && payloadLen > 0
            ? new ReadOnlySpan<byte>(payloadPtr, payloadLen).ToArray()
            : [];
        string? roomCode = roomCodePtr != null ? Marshal.PtrToStringUTF8((nint)roomCodePtr) : null;
        var pkt = new RelayPacket(frame, channel, playerSlot, flags, payload);
        _ = Task.Run(() => client.PushPacketAsync(pkt, roomCode));
        return 1;
    }

    public void StartNativePump(nint nativeContext)
    {
        StopPump(closeIfHost: false);
        _nativeContext = nativeContext;
        _pumpCts = new CancellationTokenSource();
        var ct = _pumpCts.Token;
        _pumpTask = Task.Run(async () =>
        {
            long lastHeartbeat = 0;
            var knownPeers = new HashSet<string>(StringComparer.Ordinal);
            while (!ct.IsCancellationRequested)
            {
                try
                {
                    long now = Environment.TickCount64;
                    if (now - lastHeartbeat >= 4000)
                    {
                        await HeartbeatAsync(ct: ct).ConfigureAwait(false);
                        lastHeartbeat = now;
                    }
                    var packets = await PullPacketsAsync(ct: ct).ConfigureAwait(false);
                    foreach (var p in packets)
                    {
                        if (!string.IsNullOrWhiteSpace(p.SenderPeerId)) knownPeers.Add(p.SenderPeerId);
                        if (_nativeContext != nint.Zero)
                        {
                            NativeSaturnInterop.NetplayPushRelayPacket(
                                _nativeContext,
                                p.Packet.Frame,
                                p.Packet.Channel,
                                p.Packet.PlayerSlot,
                                p.Packet.Flags,
                                p.Packet.Payload);
                        }
                        RemotePacketReceived?.Invoke(p);
                    }
                    if (_nativeContext != nint.Zero && packets.Count > 0)
                    {
                        NativeSaturnInterop.NetplaySetRelayInfo(_nativeContext, Math.Max(2, knownPeers.Count + 1), 25);
                    }
                    await Task.Delay(packets.Count > 0 ? 25 : 60, ct).ConfigureAwait(false);
                }
                catch (OperationCanceledException)
                {
                    break;
                }
                catch
                {
                    await Task.Delay(250, ct).ConfigureAwait(false);
                }
            }
        }, ct);
    }

    public void StopPump(bool closeIfHost = true)
    {
        lock (s_activeCallbackLock)
        {
            if (ReferenceEquals(s_activeRelayForCallback, this))
            {
                s_activeRelayForCallback = null;
            }
        }
        try { _pumpCts?.Cancel(); } catch { }
        _pumpCts?.Dispose();
        _pumpCts = null;
        _pumpTask = null;

        if (closeIfHost && _isHost && !string.IsNullOrWhiteSpace(ActiveRoomCode) && !string.IsNullOrWhiteSpace(ActivePeerId))
        {
            string rc = ActiveRoomCode;
            string host = ActivePeerId;
            _ = Task.Run(() => CloseRoomAsync(rc, host));
        }
        ActiveRoomCode = string.Empty;
        _isHost = false;
        _nativeContext = nint.Zero;
    }

    public void Dispose()
    {
        StopPump(closeIfHost: true);
    }

    private async Task<JsonDocument?> PostObjectAsync(JsonObject body, CancellationToken ct)
    {
        try
        {
            string raw = await _postJson(_endpointUrl, body.ToJsonString(), ct).ConfigureAwait(false);
            if (string.IsNullOrWhiteSpace(raw)) return null;
            return JsonDocument.Parse(raw);
        }
        catch
        {
            return null;
        }
    }

    private static async Task<string> DefaultPostJsonAsync(string url, string jsonBody, CancellationToken ct)
    {
        using var req = new HttpRequestMessage(HttpMethod.Post, url)
        {
            Content = new StringContent(jsonBody, Encoding.UTF8, "application/json"),
        };
        using var resp = await s_defaultHttp.SendAsync(req, ct).ConfigureAwait(false);
        return await resp.Content.ReadAsStringAsync(ct).ConfigureAwait(false);
    }

    private static bool IsOk(JsonElement root) =>
        root.ValueKind == JsonValueKind.Object &&
        root.TryGetProperty("ok", out var okEl) &&
        okEl.ValueKind == JsonValueKind.True;

    private static string ReadStr(JsonElement obj, params string[] keys)
    {
        foreach (string k in keys)
        {
            if (obj.TryGetProperty(k, out var el) && el.ValueKind == JsonValueKind.String)
            {
                return el.GetString() ?? string.Empty;
            }
        }
        return string.Empty;
    }

    private static int? ReadInt(JsonElement obj, params string[] keys)
    {
        foreach (string k in keys)
        {
            if (obj.TryGetProperty(k, out var el) && el.ValueKind == JsonValueKind.Number && el.TryGetInt32(out int v))
            {
                return v;
            }
        }
        return null;
    }
}

file static class StringExt
{
    public static string? NullIfEmpty(this string s) => string.IsNullOrWhiteSpace(s) ? null : s;
}
