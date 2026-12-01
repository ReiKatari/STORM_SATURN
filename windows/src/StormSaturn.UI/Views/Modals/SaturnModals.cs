// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Diagnostics;
using System.Reflection;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Layout;
using Avalonia.Media;
using Storm.AuroraFluid.Kit.Controls;
using Storm.AuroraFluid.Kit.Icons;
using Storm.AuroraFluid.Kit.Themes;
using StormSaturn.Core.Configuration;
using StormSaturn.Core.Engine;
using StormSaturn.Core.Localization;
using StormSaturn.Core.Native;
using StormSaturn.Core.Paths;
using StormSaturn.Core.Subsystems;
using StormSaturn.UI.Common;

namespace StormSaturn.UI.Views.Modals;

public sealed class DropImportOverlay : Border
{
    public DropImportOverlay()
    {
        IsHitTestVisible = false;
        Background = new SolidColorBrush(Color.FromArgb(200, 10, 14, 28));
        Child = new AuroraGlassCard
        {
            Width = 480,
            Padding = new Thickness(28),
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center,
            SpotlightEnabled = true,
            Content = new StackPanel
            {
                Spacing = 10,
                HorizontalAlignment = HorizontalAlignment.Center,
                Children =
                {
                    new AuroraVectorIcon { Kind = AuroraIconKind.ImportBox, Size = 42, HorizontalAlignment = HorizontalAlignment.Center },
                    new TextBlock { Text = LocalizationService.T("DropTitle"), FontSize = 18, FontWeight = FontWeight.Black, Foreground = Brushes.White, HorizontalAlignment = HorizontalAlignment.Center },
                    new TextBlock { Text = ".chd / .cue / .ccd / .iso / .mds / .m3u / .zip / .7z", FontSize = 12, Foreground = new SolidColorBrush(Color.Parse("#CBD5E1")), HorizontalAlignment = HorizontalAlignment.Center }
                }
            }
        };
    }
}

public sealed class GameDetailsModal : AuroraGlassCard
{
    private readonly SaturnGameRecord _game;
    private readonly string _gameKey;
    private readonly StackPanel _tabBar;
    private readonly ContentControl _tabContent;
    private readonly TextBlock _headerTitleText;
    private readonly TextBlock _playBtnLabel;
    private readonly TextBlock _closeBtnLabel;
    private int _selectedTab;

    public event Action? CloseRequested;

    public GameDetailsModal(SaturnGameRecord game, int initialTab = 0)
    {
        _game = game;
        _gameKey = !string.IsNullOrWhiteSpace(game.FileName) ? game.FileName : game.ProductId;
        _selectedTab = Math.Clamp(initialTab, 0, 4);
        Width = 660;
        Height = 520;
        Padding = new Thickness(20);
        SpotlightEnabled = true;

        var mainGrid = new Grid { RowDefinitions = new RowDefinitions("Auto,Auto,*,Auto") };

        // 1. Header with Circular Close Button
        var header = new Grid { ColumnDefinitions = new ColumnDefinitions("Auto,*,Auto"), Margin = new Thickness(0, 0, 0, 10) };
        var titleStack = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, VerticalAlignment = VerticalAlignment.Center };
        titleStack.Children.Add(new AuroraVectorIcon { Kind = AuroraIconKind.RomCartridge, Size = 20, VerticalAlignment = VerticalAlignment.Center });
        string titleSuffix = string.IsNullOrWhiteSpace(game.ProductId) ? string.Empty : $" ({game.ProductId})";
        _headerTitleText = new TextBlock
        {
            Text = $"{game.GetDisplayTitle()}{titleSuffix}",
            FontSize = 14,
            FontWeight = FontWeight.Bold,
            VerticalAlignment = VerticalAlignment.Center,
            TextTrimming = TextTrimming.CharacterEllipsis,
            MaxWidth = 530
        };
        titleStack.Children.Add(_headerTitleText);
        header.Children.Add(titleStack);
        Grid.SetColumn(titleStack, 0);

        var closeIconBtn = new Button
        {
            Width = 30,
            Height = 30,
            Padding = new Thickness(0),
            CornerRadius = new CornerRadius(15),
            Background = Brushes.Transparent,
            BorderThickness = new Thickness(0),
            Cursor = new Cursor(StandardCursorType.Hand),
            HorizontalContentAlignment = HorizontalAlignment.Center,
            VerticalContentAlignment = VerticalAlignment.Center,
            Content = new AuroraVectorIcon { Kind = AuroraIconKind.WindowClose, Size = 13 }
        };
        closeIconBtn.Click += (_, _) => CloseRequested?.Invoke();
        header.Children.Add(closeIconBtn);
        Grid.SetColumn(closeIconBtn, 2);
        mainGrid.Children.Add(header);
        Grid.SetRow(header, 0);

        // 2. 5-Tab Bar (Overview, Configuration, Cheats, Achievements, Saves)
        _tabBar = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 6, Margin = new Thickness(0, 0, 0, 12) };
        BuildTabBar();
        mainGrid.Children.Add(_tabBar);
        Grid.SetRow(_tabBar, 1);

        // 3. Scrollable Tab Content
        _tabContent = new ContentControl();
        var scroller = new ScrollViewer
        {
            HorizontalScrollBarVisibility = Avalonia.Controls.Primitives.ScrollBarVisibility.Disabled,
            VerticalScrollBarVisibility = Avalonia.Controls.Primitives.ScrollBarVisibility.Auto,
            Content = _tabContent
        };
        mainGrid.Children.Add(scroller);
        Grid.SetRow(scroller, 2);

        // 4. Footer Quick Actions (Play + Close)
        var footer = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 8,
            HorizontalAlignment = HorizontalAlignment.Right,
            Margin = new Thickness(0, 10, 0, 0)
        };
        _playBtnLabel = new TextBlock { Text = LocalizationService.T("LaunchGame"), FontWeight = FontWeight.Bold, VerticalAlignment = VerticalAlignment.Center };
        var playBtn = new AuroraVolumetricButton { Height = 34, Padding = new Thickness(16, 0), Content = _playBtnLabel };
        playBtn.Click += (_, _) => { CloseRequested?.Invoke(); StormSaturnUiState.Instance.StartEmulation(_game); };
        footer.Children.Add(playBtn);

        _closeBtnLabel = new TextBlock { Text = LocalizationService.T("ActionClose"), VerticalAlignment = VerticalAlignment.Center };
        var closeBtn = new AuroraVolumetricButton { Height = 34, Padding = new Thickness(14, 0), Content = _closeBtnLabel };
        closeBtn.Click += (_, _) => CloseRequested?.Invoke();
        footer.Children.Add(closeBtn);
        mainGrid.Children.Add(footer);
        Grid.SetRow(footer, 3);

        Content = mainGrid;

        StormThemeBrushes.BindTheme(this, () =>
        {
            _headerTitleText.Foreground = StormThemeBrushes.Accent;
            BuildTabBar();
            LoadTab(_selectedTab);
        });

        LoadTab(_selectedTab);
    }

    private void BuildTabBar()
    {
        _tabBar.Children.Clear();
        AddTabHeader(0, AuroraIconKind.InfoCrystal, LocalizationService.T("DetailsTabOverview"));
        AddTabHeader(1, AuroraIconKind.SettingsCore, LocalizationService.T("DetailsTabConfig"));
        AddTabHeader(2, AuroraIconKind.CheatMatrix, LocalizationService.T("DetailsTabCheats"));
        AddTabHeader(3, AuroraIconKind.TrophyCrown, LocalizationService.T("DetailsTabAchievements"));
        AddTabHeader(4, AuroraIconKind.SaveSlotRibbon, LocalizationService.T("DetailsTabSaves"));
    }

    private void AddTabHeader(int index, AuroraIconKind icon, string title)
    {
        bool active = _selectedTab == index;
        var st = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 5, VerticalAlignment = VerticalAlignment.Center };
        st.Children.Add(new AuroraVectorIcon { Kind = icon, Size = 13.5, VerticalAlignment = VerticalAlignment.Center });
        st.Children.Add(new TextBlock
        {
            Text = title,
            FontSize = 11,
            FontWeight = active ? FontWeight.Bold : FontWeight.SemiBold,
            Foreground = active ? StormThemeBrushes.Accent : StormThemeBrushes.SecondaryText,
            VerticalAlignment = VerticalAlignment.Center
        });

        var border = new Border
        {
            Padding = new Thickness(10, 6),
            CornerRadius = new CornerRadius(8),
            Background = active ? new SolidColorBrush(Color.FromArgb(40, 56, 189, 248)) : StormThemeBrushes.RowSurface,
            BorderBrush = active ? StormThemeBrushes.Accent : StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            Cursor = new Cursor(StandardCursorType.Hand),
            Child = st
        };
        border.PointerPressed += (_, _) =>
        {
            _selectedTab = index;
            BuildTabBar();
            LoadTab(index);
        };
        _tabBar.Children.Add(border);
    }

    private void LoadTab(int index)
    {
        var stack = new StackPanel { Spacing = 8, Margin = new Thickness(0, 0, 6, 4) };
        switch (index)
        {
            case 0: BuildOverviewTab(stack); break;
            case 1: BuildConfigTab(stack); break;
            case 2: BuildCheatsTab(stack); break;
            case 3: BuildAchievementsTab(stack); break;
            case 4: BuildSavesTab(stack); break;
        }
        _tabContent.Content = stack;
    }

    private void BuildOverviewTab(StackPanel stack)
    {
        var topRow = new Grid { ColumnDefinitions = new ColumnDefinitions("Auto,*"), ColumnSpacing = 14 };
        var bmp = BitmapHelper.TryLoadBitmap(_game.CoverLocalPath, 160);
        if (bmp != null)
        {
            topRow.Children.Add(new Border
            {
                Width = 104,
                Height = 132,
                CornerRadius = new CornerRadius(8),
                ClipToBounds = true,
                BorderBrush = StormThemeBrushes.SubtleBorder,
                BorderThickness = new Thickness(1),
                Child = new Image { Source = bmp, Stretch = Stretch.UniformToFill }
            });
        }
        else
        {
            topRow.Children.Add(new Border
            {
                Width = 104,
                Height = 132,
                CornerRadius = new CornerRadius(8),
                Background = StormThemeBrushes.RowSurface,
                BorderBrush = StormThemeBrushes.SubtleBorder,
                BorderThickness = new Thickness(1),
                Child = new AuroraVectorIcon { Kind = AuroraIconKind.RomCartridge, Size = 36, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center }
            });
        }

        var metaCol = new StackPanel { Spacing = 4, VerticalAlignment = VerticalAlignment.Center };
        metaCol.Children.Add(CreateMetaRow("Product ID:", string.IsNullOrWhiteSpace(_game.ProductId) ? "-" : _game.ProductId));
        metaCol.Children.Add(CreateMetaRow(LocalizationService.T("SgwMetaVersion") + ":", string.IsNullOrWhiteSpace(_game.Version) ? "-" : _game.Version));
        metaCol.Children.Add(CreateMetaRow(LocalizationService.T("SgwMetaRegion") + ":", _game.RegionBadgeCode));
        metaCol.Children.Add(CreateMetaRow("Format:", _game.Format));
        metaCol.Children.Add(CreateMetaRow("Maker / Publisher:", string.IsNullOrWhiteSpace(_game.Maker) ? "-" : _game.Maker));
        metaCol.Children.Add(CreateMetaRow("Disc:", $"{_game.DiscNumber} / {_game.DiscTotal}"));
        metaCol.Children.Add(CreateMetaRow(LocalizationService.T("PlaytimeLabel") + ":", _game.GetFormattedPlayTime()));
        if (_game.FileSizeBytes > 0)
        {
            metaCol.Children.Add(CreateMetaRow(LocalizationService.T("DetailsFileSize") + ":", LocalizationService.FormatFileSize((long)_game.FileSizeBytes, string.Empty)));
        }
        topRow.Children.Add(metaCol);
        Grid.SetColumn(metaCol, 1);
        stack.Children.Add(topRow);

        stack.Children.Add(CreateMetaRow("RetroAchievements Hash:", string.IsNullOrWhiteSpace(_game.RaHash) ? LocalizationService.T("DetailsHashPending") : _game.RaHash));
        stack.Children.Add(CreateMetaRow("Path:", _game.FilePath));

        var actionsRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, Margin = new Thickness(0, 6, 0, 0) };
        var favBtn = new AuroraVolumetricButton { Height = 30, Padding = new Thickness(12, 0) };
        var favLabel = new TextBlock
        {
            Text = LocalizationService.T(_game.IsFavorite ? "CtxRemoveFavorite" : "CtxAddFavorite"),
            FontSize = 11.5,
            FontWeight = FontWeight.SemiBold,
            VerticalAlignment = VerticalAlignment.Center
        };
        favBtn.Content = favLabel;
        favBtn.Click += (_, _) =>
        {
            StormSaturnUiState.Instance.ToggleFavorite(_game);
            favLabel.Text = LocalizationService.T(_game.IsFavorite ? "CtxRemoveFavorite" : "CtxAddFavorite");
        };
        actionsRow.Children.Add(favBtn);

        if (!string.IsNullOrWhiteSpace(_game.FilePath) && File.Exists(_game.FilePath))
        {
            var folderBtn = new AuroraVolumetricButton { Height = 30, Padding = new Thickness(12, 0) };
            folderBtn.Content = new TextBlock { Text = LocalizationService.T("DetailsOpenFolder"), FontSize = 11.5, VerticalAlignment = VerticalAlignment.Center };
            folderBtn.Click += (_, _) => OpenFolderSelectFile(_game.FilePath);
            actionsRow.Children.Add(folderBtn);
        }
        stack.Children.Add(actionsRow);
    }

    private void BuildConfigTab(StackPanel stack)
    {
        var s = StormSaturnUiState.Instance.Settings;
        stack.Children.Add(new TextBlock
        {
            Text = LocalizationService.T("DetailsOverrideTitle"),
            FontSize = 12,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.Accent
        });

        var coreBox = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch };
        coreBox.Items.Add(LocalizationService.F("DetailsGlobalDefaultFmt", SaturnCoreCatalog.GetDescriptor(s.PreferredCore).DisplayName));
        foreach (var c in SaturnCoreCatalog.AllCores)
        {
            coreBox.Items.Add($"{c.DisplayName} - {(SaturnCoreCatalog.IsCoreAvailable(c.Id, s.YmirStandalonePath) ? LocalizationService.T("CoreStatusReady") : LocalizationService.T("CoreStatusMissing"))}");
        }

        int selIdx = 0;
        if (s.PerGameCores.TryGetValue(_game.FilePath, out int ovId))
        {
            for (int i = 0; i < SaturnCoreCatalog.AllCores.Count; i++)
            {
                if ((int)SaturnCoreCatalog.AllCores[i].Id == ovId) { selIdx = i + 1; break; }
            }
        }
        coreBox.SelectedIndex = selIdx;
        coreBox.SelectionChanged += (_, _) =>
        {
            if (coreBox.SelectedIndex <= 0) s.PerGameCores.Remove(_game.FilePath);
            else s.PerGameCores[_game.FilePath] = (int)SaturnCoreCatalog.AllCores[coreBox.SelectedIndex - 1].Id;
            StormSaturnUiState.Instance.SaveSettings(notify: true);
        };
        stack.Children.Add(coreBox);

        var cartHint = string.IsNullOrWhiteSpace(_game.CartBadgeText) ? s.Cartridge.ToString() : _game.CartBadgeText;
        stack.Children.Add(CreateMetaRow($"{LocalizationService.T("DetailsRecommendedCart")}:", cartHint));
        stack.Children.Add(CreateMetaRow($"{LocalizationService.T("Details3dControlPad")}:", _game.Supports3DPad ? LocalizationService.T("CommonYes") : LocalizationService.T("DetailsStandard6Btn")));
        stack.Children.Add(CreateMetaRow($"{LocalizationService.T("DetailsResolutionScale")}:", $"{s.ResolutionScale}x"));
        string d3dName = LocalizationService.T(s.Depth3DMode switch { Saturn3DMode.GyroParallax => "D3dParallax", Saturn3DMode.Anaglyph => "D3dAnaglyph", Saturn3DMode.SbsXr => "D3dSbsXr", Saturn3DMode.SbsFull => "D3dSbsFull", Saturn3DMode.Interlaced => "D3dInterlaced", Saturn3DMode.CardboardVr => "D3dCardboard", Saturn3DMode.ReverseInterlaced => "D3dReverseInterlaced", _ => "D3dOff" });
        stack.Children.Add(CreateMetaRow($"{LocalizationService.T("Depth3DTitle")}:", d3dName));

        var openSettingsBtn = new AuroraVolumetricButton { Height = 32, HorizontalAlignment = HorizontalAlignment.Left, Padding = new Thickness(14, 0), Margin = new Thickness(0, 6, 0, 0) };
        openSettingsBtn.Content = new TextBlock { Text = LocalizationService.T("DetailsOpenSettings"), FontSize = 11.5, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center };
        openSettingsBtn.Click += (_, _) =>
        {
            CloseRequested?.Invoke();
            StormSaturnUiState.Instance.RequestSettingsTab(0);
        };
        stack.Children.Add(openSettingsBtn);
    }

    private void BuildCheatsTab(StackPanel stack)
    {
        var cheats = StormSaturnUiState.Instance.Cheats;
        cheats.LoadCheatsForGame(_gameKey);

        stack.Children.Add(new TextBlock
        {
            Text = LocalizationService.T("DetailsCheatsHeader"),
            FontSize = 11,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.Accent
        });

        if (StormSaturnUiState.Instance.RetroAchievements.IsHardcoreMode)
        {
            stack.Children.Add(new Border
            {
                Padding = new Thickness(10, 6),
                CornerRadius = new CornerRadius(8),
                Background = new SolidColorBrush(Color.FromArgb(40, 234, 179, 8)),
                BorderBrush = new SolidColorBrush(Color.Parse("#FACC15")),
                BorderThickness = new Thickness(1),
                Child = new TextBlock { Text = LocalizationService.T("DetailsCheatHardcore"), FontSize = 11, Foreground = new SolidColorBrush(Color.Parse("#FACC15")) }
            });
        }

        var listPanel = new StackPanel { Spacing = 6 };
        void RebuildCheatRows()
        {
            listPanel.Children.Clear();
            var list = cheats.Entries;
            if (list.Count == 0)
            {
                listPanel.Children.Add(new TextBlock
                {
                    Text = LocalizationService.T("DetailsCheatsEmpty"),
                    FontSize = 11.5,
                    Foreground = StormThemeBrushes.SecondaryText
                });
                return;
            }
            for (int i = 0; i < list.Count; i++)
            {
                int idx = i;
                var c = list[idx];
                var row = new Border
                {
                    Padding = new Thickness(10, 6),
                    CornerRadius = new CornerRadius(8),
                    Background = StormThemeBrushes.RowSurface,
                    BorderBrush = StormThemeBrushes.SubtleBorder,
                    BorderThickness = new Thickness(1)
                };
                var rg = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto") };
                var cb = new AuroraNeonCheckBox { Label = $"{c.Name} ({c.Code})", IsChecked = c.Enabled };
                cb.IsCheckedChanged += (_, _) =>
                {
                    c.Enabled = cb.IsChecked == true;
                    cheats.SaveCheats();
                    StormSaturnUiState.Instance.ApplyLiveCheats();
                };
                rg.Children.Add(cb);

                var del = new Button { Width = 28, Height = 28, Background = Brushes.Transparent, BorderThickness = new Thickness(0), Cursor = new Cursor(StandardCursorType.Hand) };
                del.Content = new AuroraVectorIcon { Kind = AuroraIconKind.TrashClean, Size = 13 };
                del.Click += (_, _) =>
                {
                    cheats.RemoveCheat(idx);
                    StormSaturnUiState.Instance.ApplyLiveCheats();
                    RebuildCheatRows();
                };
                rg.Children.Add(del);
                Grid.SetColumn(del, 1);

                row.Child = rg;
                listPanel.Children.Add(row);
            }
        }
        RebuildCheatRows();
        stack.Children.Add(listPanel);

        var nameBox = new TextBox { PlaceholderText = LocalizationService.T("DetailsCheatNameHint"), Height = 32 };
        var codeBox = new TextBox { PlaceholderText = LocalizationService.T("DetailsCheatCodeHint"), Height = 54, AcceptsReturn = true, TextWrapping = TextWrapping.Wrap };
        var statusMsg = new TextBlock { FontSize = 11, Foreground = StormThemeBrushes.Accent };

        var addBtn = new AuroraVolumetricButton { Height = 30, HorizontalAlignment = HorizontalAlignment.Left, Padding = new Thickness(14, 0) };
        addBtn.Content = new TextBlock { Text = LocalizationService.T("DetailsCheatAddBtn"), FontSize = 11.5, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center };
        addBtn.Click += (_, _) =>
        {
            string title = (nameBox.Text ?? string.Empty).Trim();
            string code = (codeBox.Text ?? string.Empty).Trim();
            if (string.IsNullOrWhiteSpace(title) || string.IsNullOrWhiteSpace(code))
            {
                statusMsg.Text = LocalizationService.T("DetailsCheatValidation");
                return;
            }
            cheats.AddOrUpdateCheat(title, code, enabled: true);
            StormSaturnUiState.Instance.ApplyLiveCheats();
            nameBox.Text = string.Empty;
            codeBox.Text = string.Empty;
            statusMsg.Text = LocalizationService.F("DetailsCheatAddedFmt", title);
            RebuildCheatRows();
        };

        stack.Children.Add(new TextBlock { Text = LocalizationService.T("DetailsCheatAddHeader"), FontSize = 10.5, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.SecondaryText, Margin = new Thickness(0, 6, 0, 0) });
        stack.Children.Add(nameBox);
        stack.Children.Add(codeBox);
        stack.Children.Add(addBtn);
        stack.Children.Add(statusMsg);
    }

    private void BuildAchievementsTab(StackPanel stack)
    {
        var ra = StormSaturnUiState.Instance.RetroAchievements;
        stack.Children.Add(new TextBlock { Text = "RETROACHIEVEMENTS", FontSize = 11, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.Accent });
        stack.Children.Add(CreateMetaRow(LocalizationService.T("DetailsRaAccount") + ":", ra.IsLoggedIn ? ra.Username : LocalizationService.T("DetailsRaNotSet")));
        stack.Children.Add(CreateMetaRow("Hash:", string.IsNullOrWhiteSpace(_game.RaHash) ? LocalizationService.T("DetailsHashPending") : _game.RaHash));
        stack.Children.Add(CreateMetaRow(LocalizationService.T("DetailsRaHardcore") + ":", LocalizationService.T(ra.IsHardcoreMode ? "DetailsRaHardcoreOn" : "DetailsRaHardcoreOff")));
        stack.Children.Add(CreateMetaRow(LocalizationService.T("DetailsRaRichPresence") + ":", LocalizationService.T(ra.IsRichPresenceEnabled ? "SwitchOn" : "SwitchOff")));

        var openAchBtn = new AuroraVolumetricButton { Height = 32, HorizontalAlignment = HorizontalAlignment.Left, Padding = new Thickness(14, 0), Margin = new Thickness(0, 6, 0, 0) };
        openAchBtn.Content = new TextBlock { Text = LocalizationService.T("DetailsOpenAchievements"), FontSize = 11.5, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center };
        openAchBtn.Click += (_, _) =>
        {
            CloseRequested?.Invoke();
            StormSaturnUiState.Instance.SetNavSection(NavSectionKind.Achievements);
        };
        stack.Children.Add(openAchBtn);
    }

    private void BuildSavesTab(StackPanel stack)
    {
        string bkrPath = SaturnPaths.GetBackupRamPath(_gameKey);
        bool bkrExists = File.Exists(bkrPath);
        stack.Children.Add(CreateMetaRow(
            LocalizationService.T("DetailsBackupRam") + ":",
            bkrExists ? $"{LocalizationService.FormatFileSize(new FileInfo(bkrPath).Length, string.Empty)} | {bkrPath}" : LocalizationService.T("DetailsBackupMissing")));

        stack.Children.Add(new TextBlock
        {
            Text = LocalizationService.T("DetailsSaveStatesHeader"),
            FontSize = 10.5,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.Accent,
            Margin = new Thickness(0, 6, 0, 0)
        });

        var saveService = new SaveStateService();
        var slots = saveService.ListSlots(_gameKey);
        foreach (var slot in slots)
        {
            string slotLabel = slot.SlotIndex == 0
                ? LocalizationService.T("DetailsQuickSlot")
                : LocalizationService.F("DetailsSlotFmt", slot.SlotIndex);
            string detail = slot.Exists
                ? $"{LocalizationService.FormatFileSize(slot.SizeBytes, string.Empty)} | {slot.TimestampUtc?.ToLocalTime():dd.MM.yyyy HH:mm}"
                : LocalizationService.T("DetailsSlotEmpty");

            var row = new Border
            {
                Padding = new Thickness(10, 6),
                CornerRadius = new CornerRadius(8),
                Background = StormThemeBrushes.RowSurface,
                BorderBrush = StormThemeBrushes.SubtleBorder,
                BorderThickness = new Thickness(1)
            };
            var g = new Grid { ColumnDefinitions = new ColumnDefinitions("125,*,Auto") };
            g.Children.Add(new TextBlock { Text = slotLabel, FontSize = 11.5, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.PrimaryText, VerticalAlignment = VerticalAlignment.Center });
            var dt = new TextBlock { Text = detail, FontSize = 11, Foreground = StormThemeBrushes.SecondaryText, VerticalAlignment = VerticalAlignment.Center };
            g.Children.Add(dt);
            Grid.SetColumn(dt, 1);

            if (slot.Exists)
            {
                int slotIdx = slot.SlotIndex;
                var delBtn = new Button { Width = 28, Height = 28, Background = Brushes.Transparent, BorderThickness = new Thickness(0), Cursor = new Cursor(StandardCursorType.Hand) };
                delBtn.Content = new AuroraVectorIcon { Kind = AuroraIconKind.TrashClean, Size = 13 };
                delBtn.Click += (_, _) =>
                {
                    saveService.DeleteSlot(_gameKey, slotIdx);
                    LoadTab(4);
                };
                g.Children.Add(delBtn);
                Grid.SetColumn(delBtn, 2);
            }
            row.Child = g;
            stack.Children.Add(row);
        }

        var openFolderBtn = new AuroraVolumetricButton { Height = 30, HorizontalAlignment = HorizontalAlignment.Left, Padding = new Thickness(12, 0), Margin = new Thickness(0, 6, 0, 0) };
        openFolderBtn.Content = new TextBlock { Text = LocalizationService.T("DetailsOpenSavesFolder"), FontSize = 11.5, VerticalAlignment = VerticalAlignment.Center };
        openFolderBtn.Click += (_, _) =>
        {
            try
            {
                SaturnPaths.EnsureDirectories();
                Process.Start(new ProcessStartInfo("explorer.exe", $"\"{SaturnPaths.SavesDirectory}\"") { UseShellExecute = true });
            }
            catch { }
        };
        stack.Children.Add(openFolderBtn);
    }

    private static Grid CreateMetaRow(string label, string val)
    {
        var g = new Grid { ColumnDefinitions = new ColumnDefinitions("170,*"), Margin = new Thickness(0, 2) };
        g.Children.Add(new TextBlock { Text = label, FontSize = 11, Foreground = StormThemeBrushes.SecondaryText, VerticalAlignment = VerticalAlignment.Center });
        var vt = new TextBlock { Text = val, FontSize = 11, FontWeight = FontWeight.SemiBold, Foreground = StormThemeBrushes.PrimaryText, TextTrimming = TextTrimming.CharacterEllipsis, VerticalAlignment = VerticalAlignment.Center };
        g.Children.Add(vt);
        Grid.SetColumn(vt, 1);
        return g;
    }

    private static void OpenFolderSelectFile(string filePath)
    {
        try
        {
            if (OperatingSystem.IsWindows())
            {
                Process.Start(new ProcessStartInfo("explorer.exe", $"/select,\"{filePath}\"") { UseShellExecute = true });
            }
        }
        catch { }
    }
}

public sealed class StormUpdateModal : AuroraGlassCard
{
    public enum UpdateModalMode { Checking, UpdateAvailable, UpToDate, Error }

    private readonly StackPanel _bodyHost;
    private readonly Action? _onRetry;
    private CancellationTokenSource? _cts;
    private bool _isDownloading;

    public event Action? CloseRequested;

    public StormUpdateModal(UpdateModalMode mode, StormUpdateCheckResult? result = null, Action? onRetry = null)
    {
        _onRetry = onRetry;
        Width = 560;
        MaxHeight = 640;
        Padding = new Thickness(20);
        SpotlightEnabled = true;
        _bodyHost = new StackPanel { Spacing = 12 };
        Content = _bodyHost;
        RenderState(mode, result);
    }

    public void UpdateState(UpdateModalMode mode, StormUpdateCheckResult? result = null) => RenderState(mode, result);

    public void RequestSafeClose()
    {
        if (_isDownloading) { _cts?.Cancel(); return; }
        CloseRequested?.Invoke();
    }

    private void RenderState(UpdateModalMode mode, StormUpdateCheckResult? res)
    {
        _bodyHost.Children.Clear();
        string curVer = StormUpdateService.StripVersionPrefix(
            Assembly.GetEntryAssembly()?.GetName().Version?.ToString(3) ?? LocalizationService.AppVersion);

        _bodyHost.Children.Add(new TextBlock { Text = $"STORM SATURN {curVer}", FontSize = 18, FontWeight = FontWeight.Black, Foreground = StormThemeBrushes.Accent });

        if (mode == UpdateModalMode.Checking)
        {
            _bodyHost.Children.Add(new TextBlock { Text = LocalizationService.T("UpdateChecking"), FontSize = 13, Foreground = StormThemeBrushes.PrimaryText });
        }
        else if (mode == UpdateModalMode.UpToDate)
        {
            _bodyHost.Children.Add(new TextBlock { Text = $"{LocalizationService.T("UpdateUpToDate")} ({curVer})", FontSize = 13, Foreground = StormThemeBrushes.PrimaryText });
        }
        else if (mode == UpdateModalMode.Error)
        {
            _bodyHost.Children.Add(new TextBlock { Text = res?.ErrorMessage ?? LocalizationService.T("UpdateFailed"), FontSize = 12.5, Foreground = new SolidColorBrush(Color.Parse("#FCA5A5")), TextWrapping = TextWrapping.Wrap });
        }
        else if (mode == UpdateModalMode.UpdateAvailable && res != null)
        {
            string latestClean = StormUpdateService.StripVersionPrefix(res.LatestVersion.ToString(3));
            _bodyHost.Children.Add(new TextBlock { Text = $"{LocalizationService.T("UpdateAvailable")}: {latestClean} ({res.SourceMirror})", FontSize = 14, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.PrimaryText });
            string localizedNotes = StormUpdateService.SelectLocalizedReleaseNotes(res.Changelog, LocalizationService.CurrentLanguage);
            _bodyHost.Children.Add(new ScrollViewer
            {
                MaxHeight = 280,
                Content = new TextBlock { Text = string.IsNullOrWhiteSpace(localizedNotes) ? LocalizationService.T("UpdatePkgReady") : localizedNotes, FontSize = 12, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap }
            });

            var progBar = new ProgressBar { Minimum = 0, Maximum = 100, IsVisible = false, Height = 8 };
            var statusLbl = new TextBlock { FontSize = 11, Foreground = StormThemeBrushes.SecondaryText, IsVisible = false };
            _bodyHost.Children.Add(progBar);
            _bodyHost.Children.Add(statusLbl);

            var dlBtn = new AuroraVolumetricButton { Height = 36, Padding = new Thickness(16, 0) };
            dlBtn.Content = new TextBlock { Text = LocalizationService.T("UpdateDownload"), FontWeight = FontWeight.Bold, VerticalAlignment = VerticalAlignment.Center };
            dlBtn.Click += async (_, _) =>
            {
                if (_isDownloading) return;
                _isDownloading = true;
                _cts = new CancellationTokenSource();
                progBar.IsVisible = true;
                statusLbl.IsVisible = true;
                string dest = Path.Combine(Path.GetTempPath(), string.IsNullOrWhiteSpace(res.AssetName) ? $"STORM_SATURN_{latestClean}_Setup.exe" : res.AssetName);
                var prog = new Progress<StormUpdateProgress>(p =>
                {
                    Avalonia.Threading.Dispatcher.UIThread.Post(() =>
                    {
                        if (p.TotalBytes > 0) progBar.Value = Math.Clamp(100.0 * p.DownloadedBytes / p.TotalBytes, 0, 100);
                        statusLbl.Text = $"{p.DownloadedBytes / (1024.0 * 1024.0):0.0} MB | {p.SpeedMbPerSec:0.1} MB/s";
                    });
                });
                bool ok = await StormSaturnUiState.Instance.UpdateService.DownloadAndVerifyAsync(res.DownloadUrl, dest, res.ExpectedSha256, prog, _cts.Token);
                _isDownloading = false;
                if (ok && dest.EndsWith(".exe", StringComparison.OrdinalIgnoreCase))
                {
                    try { Process.Start(new ProcessStartInfo(dest) { UseShellExecute = true }); } catch { }
                }
            };
            _bodyHost.Children.Add(dlBtn);
        }

        var btnRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, HorizontalAlignment = HorizontalAlignment.Right };
        if (mode == UpdateModalMode.Error && _onRetry != null)
        {
            var retryBtn = new AuroraVolumetricButton { Height = 32, Padding = new Thickness(12, 0) };
            retryBtn.Content = new TextBlock { Text = LocalizationService.T("ActionRetry"), VerticalAlignment = VerticalAlignment.Center };
            retryBtn.Click += (_, _) => _onRetry();
            btnRow.Children.Add(retryBtn);
        }
        var closeBtn = new AuroraVolumetricButton { Height = 32, Padding = new Thickness(14, 0) };
        closeBtn.Content = new TextBlock { Text = LocalizationService.T("ActionClose"), VerticalAlignment = VerticalAlignment.Center };
        closeBtn.Click += (_, _) => RequestSafeClose();
        btnRow.Children.Add(closeBtn);
        _bodyHost.Children.Add(btnRow);
    }
}
