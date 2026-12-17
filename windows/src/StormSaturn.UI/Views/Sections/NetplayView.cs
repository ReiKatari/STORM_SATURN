// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Threading;
using Storm.AuroraFluid.Kit.Controls;
using Storm.AuroraFluid.Kit.Icons;
using Storm.AuroraFluid.Kit.Services;
using StormSaturn.Core.Localization;
using StormSaturn.Core.Native;
using StormSaturn.Core.Subsystems;
using StormSaturn.UI.Common;

namespace StormSaturn.UI.Views.Sections;

public sealed class NetplayView : ScrollViewer
{
    private readonly TextBlock _titleBlock;
    private readonly TextBlock _statusText;
    private readonly TextBlock _modeLabel;
    private readonly TextBlock _roleLabel;
    private readonly TextBlock _roomLabel;
    private readonly TextBlock _hostIpLabel;
    private readonly TextBlock _portLabel;
    private readonly TextBlock _roomsHeader;
    private readonly ComboBox _modeCombo;
    private readonly ComboBox _roleCombo;
    private readonly TextBox _roomBox;
    private readonly TextBox _hostIpBox;
    private readonly TextBox _portBox;
    private readonly Grid _roleRow;
    private readonly Grid _roomRow;
    private readonly Grid _hostIpRow;
    private readonly Grid _portRow;
    private readonly AuroraVolumetricButton _newCodeBtn;
    private readonly TextBlock _newCodeLbl;
    private readonly StackPanel _roomsStack;
    private readonly TextBlock _connectLbl;
    private readonly TextBlock _disconnectLbl;
    private readonly TextBlock _scanLbl;

    private readonly StormInternetRelayClient _relayClient = new();
    private nint _ownedNativeCtx;
    private nint _borrowedLiveCtx;
    private bool _connected;
    private string _activeEndpoint = string.Empty;

    public NetplayView()
    {
        Margin = new Thickness(16, 8, 16, 8);
        Padding = new Thickness(0, 0, 14, 0);

        var rootStack = new StackPanel { Spacing = 14 };
        var card = new AuroraGlassCard { Padding = new Thickness(18), SpotlightEnabled = true };
        var stack = new StackPanel { Spacing = 10 };

        var titleRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, VerticalAlignment = VerticalAlignment.Center };
        titleRow.Children.Add(new AuroraVectorIcon { Kind = AuroraIconKind.WifiGlobe, Size = 22, VerticalAlignment = VerticalAlignment.Center });
        _titleBlock = new TextBlock { Text = LocalizationService.T("MpSectionTitle"), FontSize = 15, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.Accent, TextWrapping = TextWrapping.Wrap };
        titleRow.Children.Add(_titleBlock);
        stack.Children.Add(titleRow);

        _statusText = new TextBlock { Text = LocalizationService.T("MpDisconnected"), FontSize = 12.5, FontWeight = FontWeight.SemiBold, Foreground = StormThemeBrushes.PrimaryText, TextWrapping = TextWrapping.Wrap };
        stack.Children.Add(_statusText);

        var inputs = new StackPanel { Spacing = 6 };
        _modeLabel = new TextBlock { Text = LocalizationService.T("NavNetplay"), FontSize = 11.5, Foreground = StormThemeBrushes.SecondaryText, VerticalAlignment = VerticalAlignment.Center };
        _modeCombo = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch };
        PopulateModes();
        _modeCombo.SelectionChanged += (_, _) => UpdateInputVisibility();
        inputs.Children.Add(MakeRow(_modeLabel, _modeCombo));

        _roleLabel = new TextBlock { Text = LocalizationService.T("MpRoleLabel"), FontSize = 11.5, Foreground = StormThemeBrushes.SecondaryText, VerticalAlignment = VerticalAlignment.Center };
        _roleCombo = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch };
        PopulateRoles();
        _roleCombo.SelectionChanged += (_, _) => UpdateInputVisibility();
        _roleRow = MakeRow(_roleLabel, _roleCombo);
        inputs.Children.Add(_roleRow);

        _roomLabel = new TextBlock { Text = LocalizationService.T("MpRoomLabel"), FontSize = 11.5, Foreground = StormThemeBrushes.SecondaryText, VerticalAlignment = VerticalAlignment.Center };
        _roomBox = new TextBox { Text = StormInternetRelayClient.GenerateRoomCode("SAT") };
        _newCodeLbl = new TextBlock { Text = LocalizationService.T("MpBtnNewCode"), FontSize = 11.5, FontWeight = FontWeight.SemiBold, Foreground = StormThemeBrushes.PrimaryText, VerticalAlignment = VerticalAlignment.Center };
        _newCodeBtn = new AuroraVolumetricButton { Height = 32, Padding = new Thickness(10, 0), Content = _newCodeLbl };
        _newCodeBtn.Click += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            _roomBox.Text = StormInternetRelayClient.GenerateRoomCode("SAT");
        };
        var roomGrid = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto"), ColumnSpacing = 8 };
        roomGrid.Children.Add(_roomBox);
        roomGrid.Children.Add(_newCodeBtn);
        Grid.SetColumn(_newCodeBtn, 1);
        _roomRow = MakeRow(_roomLabel, roomGrid);
        inputs.Children.Add(_roomRow);

        _hostIpLabel = new TextBlock { Text = LocalizationService.T("MpHostIpLabel"), FontSize = 11.5, Foreground = StormThemeBrushes.SecondaryText, VerticalAlignment = VerticalAlignment.Center };
        _hostIpBox = new TextBox { Text = "127.0.0.1" };
        _hostIpRow = MakeRow(_hostIpLabel, _hostIpBox);
        inputs.Children.Add(_hostIpRow);

        _portLabel = new TextBlock { Text = LocalizationService.T("MpPortLabel"), FontSize = 11.5, Foreground = StormThemeBrushes.SecondaryText, VerticalAlignment = VerticalAlignment.Center };
        _portBox = new TextBox { Text = "54325" };
        _portRow = MakeRow(_portLabel, _portBox);
        inputs.Children.Add(_portRow);
        stack.Children.Add(inputs);

        var btnRow = new WrapPanel { Orientation = Orientation.Horizontal };
        _connectLbl = new TextBlock { Text = LocalizationService.T("MpBtnConnect"), FontSize = 12, FontWeight = FontWeight.SemiBold, Foreground = Brushes.White, VerticalAlignment = VerticalAlignment.Center };
        var connectBtn = new AuroraVolumetricButton { Height = 34, Padding = new Thickness(14, 0), Margin = new Thickness(0, 0, 8, 6), IsHero = true, Content = _connectLbl };
        connectBtn.Click += async (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            await ConnectAsync();
        };

        _disconnectLbl = new TextBlock { Text = LocalizationService.T("MpBtnDisconnect"), FontSize = 12, FontWeight = FontWeight.SemiBold, Foreground = StormThemeBrushes.PrimaryText, VerticalAlignment = VerticalAlignment.Center };
        var disconnectBtn = new AuroraVolumetricButton { Height = 34, Padding = new Thickness(14, 0), Margin = new Thickness(0, 0, 8, 6), Content = _disconnectLbl };
        disconnectBtn.Click += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            DisconnectSession();
        };

        _scanLbl = new TextBlock { Text = LocalizationService.T("MpBtnScanRooms"), FontSize = 12, FontWeight = FontWeight.SemiBold, Foreground = StormThemeBrushes.PrimaryText, VerticalAlignment = VerticalAlignment.Center };
        var scanBtn = new AuroraVolumetricButton { Height = 34, Padding = new Thickness(14, 0), Margin = new Thickness(0, 0, 8, 6), Content = _scanLbl };
        scanBtn.Click += async (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            await RefreshRoomsAsync();
        };

        btnRow.Children.Add(connectBtn);
        btnRow.Children.Add(disconnectBtn);
        btnRow.Children.Add(scanBtn);
        stack.Children.Add(btnRow);
        card.Content = stack;
        rootStack.Children.Add(card);

        var roomsCard = new AuroraGlassCard { Padding = new Thickness(18) };
        var rStack = new StackPanel { Spacing = 8 };
        _roomsHeader = new TextBlock { Text = LocalizationService.T("MpRoomsHeader"), FontSize = 13.5, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.Accent };
        _roomsStack = new StackPanel { Spacing = 6 };
        rStack.Children.Add(_roomsHeader);
        rStack.Children.Add(_roomsStack);
        roomsCard.Content = rStack;
        rootStack.Children.Add(roomsCard);

        Content = rootStack;
        UpdateInputVisibility();
        ClearRoomsEmpty();

        DetachedFromVisualTree += (_, _) => DisposeResources();
        LocalizationService.LanguageChanged += _ => Dispatcher.UIThread.Post(ApplyLocalization);
        StormThemeBrushes.BindTheme(this, RefreshStatus);
    }

    private SaturnNetplayModeOption SelectedMode =>
        (SaturnNetplayModeOption)Math.Clamp(_modeCombo.SelectedIndex, 0, 3);

    private bool IsHostRole => _roleCombo.SelectedIndex <= 0;

    private nint EnsureNativeContext()
    {
        var emu = StormSaturnUiState.Instance.Emulator;
        if (emu.IsRunning && emu.NativeContext != nint.Zero)
        {
            _borrowedLiveCtx = emu.NativeContext;
            return _borrowedLiveCtx;
        }
        _borrowedLiveCtx = nint.Zero;
        if (_ownedNativeCtx == nint.Zero && NativeSaturnInterop.IsAvailable)
        {
            _ownedNativeCtx = NativeSaturnInterop.storm_saturn_create();
        }
        return _ownedNativeCtx;
    }

    private void DisposeResources()
    {
        if (!_connected || _borrowedLiveCtx == nint.Zero)
        {
            _relayClient.Dispose();
        }
        if (_ownedNativeCtx != nint.Zero && NativeSaturnInterop.IsAvailable)
        {
            NativeSaturnInterop.NetplayStop(_ownedNativeCtx);
            NativeSaturnInterop.storm_saturn_destroy(_ownedNativeCtx);
            _ownedNativeCtx = nint.Zero;
        }
    }

    private async Task ConnectAsync()
    {
        var mode = SelectedMode;
        bool isHost = IsHostRole;
        string room = string.IsNullOrWhiteSpace(_roomBox.Text) ? StormInternetRelayClient.GenerateRoomCode("SAT") : _roomBox.Text.Trim().ToUpperInvariant();
        string ip = string.IsNullOrWhiteSpace(_hostIpBox.Text) ? "127.0.0.1" : _hostIpBox.Text.Trim();
        ushort port = ushort.TryParse(_portBox.Text, out ushort parsedPort) && parsedPort >= 1024 ? parsedPort : (ushort)54325;

        _relayClient.StopPump(closeIfHost: true);
        nint ctx = EnsureNativeContext();
        if (ctx != nint.Zero)
        {
            NativeSaturnInterop.NetplayStop(ctx);
        }

        bool ok = false;
        string endpointText = room;
        switch (mode)
        {
            case SaturnNetplayModeOption.Local:
                ok = ctx == nint.Zero || NativeSaturnInterop.NetplayStartLocal(ctx, "Sega Saturn") == 0;
                endpointText = "LOCAL";
                break;

            case SaturnNetplayModeOption.Lan:
                ok = ctx == nint.Zero || (isHost
                    ? NativeSaturnInterop.NetplayStartLanHost(ctx, "Sega Saturn", room, port) == 0
                    : NativeSaturnInterop.NetplayStartLanClient(ctx, ip, port) == 0);
                endpointText = $"{ip}:{port}";
                break;

            case SaturnNetplayModeOption.Internet:
            case SaturnNetplayModeOption.LocalOverInternet:
                string peerId = StormInternetRelayClient.GeneratePeerId("satwin");
                ok = isHost
                    ? await _relayClient.CreateRoomAsync(mode, room, "Sega Saturn", 2, peerId)
                    : await _relayClient.JoinRoomAsync(room, peerId, mode);
                if (ok)
                {
                    if (ctx != nint.Zero)
                    {
                        NativeSaturnInterop.NetplayStartInternet(
                            ctx,
                            StormInternetRelayClient.ToNativeMode(mode, isHost),
                            room,
                            isHost ? 0 : 1,
                            "Sega Saturn",
                            _relayClient.GetNativeRelaySendCallbackPointer(),
                            nint.Zero);
                    }
                    _relayClient.StartNativePump(ctx);
                    endpointText = $"{room} (SGW)";
                }
                break;
        }

        _connected = ok;
        _activeEndpoint = endpointText;
        _roomBox.Text = room;
        if (!ok)
        {
            _statusText.Foreground = new SolidColorBrush(Color.Parse("#F87171"));
            _statusText.Text = LocalizationService.T("MpConnectFailed");
        }
        else
        {
            RefreshStatus();
        }
    }

    private void DisconnectSession()
    {
        _relayClient.StopPump(closeIfHost: true);
        nint live = _borrowedLiveCtx;
        if (live != nint.Zero && NativeSaturnInterop.IsAvailable)
        {
            NativeSaturnInterop.NetplayStop(live);
        }
        _borrowedLiveCtx = nint.Zero;
        if (_ownedNativeCtx != nint.Zero && NativeSaturnInterop.IsAvailable)
        {
            NativeSaturnInterop.NetplayStop(_ownedNativeCtx);
        }
        _connected = false;
        _activeEndpoint = string.Empty;
        RefreshStatus();
    }

    private async Task RefreshRoomsAsync()
    {
        var mode = SelectedMode;
        _roomsStack.Children.Clear();

        if (mode == SaturnNetplayModeOption.Lan)
        {
            var lanRooms = await Task.Run(() => NativeSaturnInterop.NetplayDiscoverLan(600));
            if (lanRooms.Count == 0)
            {
                ClearRoomsEmpty();
                return;
            }
            foreach (var r in lanRooms)
            {
                AddDiscoveredRoomButton(r.RoomName, $"{r.HostIp}:{r.Port} | {r.GameTitle} ({r.PlayerCount})", () =>
                {
                    _roleCombo.SelectedIndex = 1;
                    _hostIpBox.Text = r.HostIp;
                    _portBox.Text = r.Port.ToString();
                    _roomBox.Text = r.RoomName;
                    _ = ConnectAsync();
                });
            }
            return;
        }

        if (mode is SaturnNetplayModeOption.Internet or SaturnNetplayModeOption.LocalOverInternet)
        {
            var rooms = await _relayClient.ListRoomsAsync(mode);
            if (rooms.Count == 0)
            {
                ClearRoomsEmpty();
                return;
            }
            foreach (var r in rooms)
            {
                AddDiscoveredRoomButton(r.RoomCode, $"{r.Mode} | {r.GameTitle} ({r.PlayerCount}/{r.MaxPlayers})", () =>
                {
                    _roleCombo.SelectedIndex = 1;
                    _roomBox.Text = r.RoomCode;
                    _ = ConnectAsync();
                });
            }
            return;
        }

        ClearRoomsEmpty();
    }

    private void AddDiscoveredRoomButton(string title, string subtitle, Action onJoin)
    {
        var lbl = new TextBlock
        {
            Text = $"{title}  |  {subtitle}",
            FontSize = 12,
            Foreground = StormThemeBrushes.PrimaryText,
            TextWrapping = TextWrapping.Wrap,
        };
        var btn = new AuroraVolumetricButton
        {
            Height = 36,
            HorizontalAlignment = HorizontalAlignment.Stretch,
            HorizontalContentAlignment = HorizontalAlignment.Left,
            Padding = new Thickness(12, 0),
            Content = lbl,
        };
        btn.Click += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            onJoin();
        };
        _roomsStack.Children.Add(btn);
    }

    private void PopulateModes()
    {
        int prev = Math.Max(0, _modeCombo.SelectedIndex);
        _modeCombo.Items.Clear();
        _modeCombo.Items.Add(LocalizationService.T("MpModeLocal"));
        _modeCombo.Items.Add(LocalizationService.T("MpModeLan"));
        _modeCombo.Items.Add(LocalizationService.T("MpModeInternet"));
        _modeCombo.Items.Add(LocalizationService.T("MpModeLocalOverInternet"));
        _modeCombo.SelectedIndex = Math.Clamp(prev, 0, 3);
    }

    private void PopulateRoles()
    {
        int prev = Math.Max(0, _roleCombo.SelectedIndex);
        _roleCombo.Items.Clear();
        _roleCombo.Items.Add(LocalizationService.T("MpRoleHost"));
        _roleCombo.Items.Add(LocalizationService.T("MpRoleJoin"));
        _roleCombo.SelectedIndex = Math.Clamp(prev, 0, 1);
    }

    private void UpdateInputVisibility()
    {
        var mode = SelectedMode;
        bool isLocal = mode == SaturnNetplayModeOption.Local;
        bool isLan = mode == SaturnNetplayModeOption.Lan;
        bool isSgw = mode is SaturnNetplayModeOption.Internet or SaturnNetplayModeOption.LocalOverInternet;
        _roleRow.IsVisible = !isLocal;
        _roomRow.IsVisible = !isLocal;
        _newCodeBtn.IsVisible = isSgw;
        _hostIpRow.IsVisible = isLan && !IsHostRole;
        _portRow.IsVisible = isLan;
    }

    private static Grid MakeRow(Control left, Control right)
    {
        var g = new Grid { ColumnDefinitions = new ColumnDefinitions("180,*"), ColumnSpacing = 12 };
        g.Children.Add(left);
        g.Children.Add(right);
        Grid.SetColumn(right, 1);
        return g;
    }

    private void RefreshStatus()
    {
        _statusText.Foreground = _connected ? new SolidColorBrush(Color.Parse("#34D399")) : StormThemeBrushes.PrimaryText;
        if (!_connected)
        {
            _statusText.Text = LocalizationService.T("MpDisconnected");
            return;
        }
        string room = string.IsNullOrWhiteSpace(_roomBox.Text) ? "STORM-SATURN-01" : _roomBox.Text.Trim();
        string ip = string.IsNullOrWhiteSpace(_hostIpBox.Text) ? "127.0.0.1" : _hostIpBox.Text.Trim();
        string port = string.IsNullOrWhiteSpace(_portBox.Text) ? "54325" : _portBox.Text.Trim();
        _statusText.Text = string.IsNullOrWhiteSpace(_activeEndpoint)
            ? LocalizationService.F("MpConnectedFmt", room, ip, port)
            : LocalizationService.F("MpConnectedFmt", room, _activeEndpoint, port);
    }

    private void ClearRoomsEmpty()
    {
        _roomsStack.Children.Clear();
        _roomsStack.Children.Add(new TextBlock { Text = LocalizationService.T("MpRoomsEmpty"), FontSize = 12, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap });
    }

    private void ApplyLocalization()
    {
        _titleBlock.Text = LocalizationService.T("MpSectionTitle");
        _modeLabel.Text = LocalizationService.T("NavNetplay");
        _roleLabel.Text = LocalizationService.T("MpRoleLabel");
        _roomLabel.Text = LocalizationService.T("MpRoomLabel");
        _hostIpLabel.Text = LocalizationService.T("MpHostIpLabel");
        _portLabel.Text = LocalizationService.T("MpPortLabel");
        _newCodeLbl.Text = LocalizationService.T("MpBtnNewCode");
        _connectLbl.Text = LocalizationService.T("MpBtnConnect");
        _disconnectLbl.Text = LocalizationService.T("MpBtnDisconnect");
        _scanLbl.Text = LocalizationService.T("MpBtnScanRooms");
        _roomsHeader.Text = LocalizationService.T("MpRoomsHeader");
        PopulateModes();
        PopulateRoles();
        UpdateInputVisibility();
        RefreshStatus();
        ClearRoomsEmpty();
    }
}
