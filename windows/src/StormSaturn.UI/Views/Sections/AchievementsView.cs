// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Threading;
using Storm.AuroraFluid.Kit.Controls;
using Storm.AuroraFluid.Kit.Icons;
using StormSaturn.Core.Localization;
using StormSaturn.Core.Subsystems;
using StormSaturn.UI.Common;

namespace StormSaturn.UI.Views.Sections;

public sealed class AchievementsView : Grid
{
    private readonly TextBlock _titleText = new() { FontSize = 17, FontWeight = FontWeight.Black, Foreground = StormThemeBrushes.Accent };
    private readonly TextBlock _profileSummary = new() { FontSize = 14, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.PrimaryText };
    private readonly TextBlock _statusLine = new() { FontSize = 12, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap };
    private readonly TextBlock _testBtnLbl;
    private readonly TextBlock _refBtnLbl;
    private readonly TextBlock _syncBtnLbl;
    private readonly TextBlock _accBtnLbl;
    private readonly CheckBox _hardcoreCheck;
    private readonly CheckBox _unofficialCheck;
    private readonly CheckBox _encoreCheck;
    private readonly StackPanel _achList = new() { Spacing = 8 };
    private bool _suppressChecks;

    public AchievementsView()
    {
        Margin = new Thickness(16, 8, 16, 12);
        RowDefinitions = new RowDefinitions("Auto,*");

        var headerCard = new AuroraGlassCard { Padding = new Thickness(16), Margin = new Thickness(0, 0, 0, 10), SpotlightEnabled = true };
        var hStack = new StackPanel { Spacing = 8 };
        _titleText.Text = LocalizationService.T("RaViewTitle");
        hStack.Children.Add(_titleText);
        hStack.Children.Add(_profileSummary);
        hStack.Children.Add(_statusLine);

        var btns = new WrapPanel { Orientation = Orientation.Horizontal };
        (var testBtn, _testBtnLbl) = MakeBtn(LocalizationService.T("RaTestConn"), async () =>
        {
            var (_, _, details) = await StormSaturnUiState.Instance.RetroAchievements.TestConnectionAsync();
            Dispatcher.UIThread.Post(() => _statusLine.Text = details);
        });
        (var refBtn, _refBtnLbl) = MakeBtn(LocalizationService.T("RaRefreshProfile"), async () =>
        {
            await StormSaturnUiState.Instance.RetroAchievements.RefreshProfileAsync();
            Dispatcher.UIThread.Post(RefreshData);
        });
        (var syncBtn, _syncBtnLbl) = MakeBtn(LocalizationService.T("RaFlushQueue"), async () =>
        {
            int n = await StormSaturnUiState.Instance.RetroAchievements.FlushOfflineQueueAsync();
            Dispatcher.UIThread.Post(() => _statusLine.Text = LocalizationService.F("RaFlushedFmt", n));
        });
        (var accBtn, _accBtnLbl) = MakeBtn(LocalizationService.T("RaAccountSettings"), () => StormSaturnUiState.Instance.RequestSettingsTab(4));

        btns.Children.Add(testBtn);
        btns.Children.Add(refBtn);
        btns.Children.Add(syncBtn);
        btns.Children.Add(accBtn);
        hStack.Children.Add(btns);

        _hardcoreCheck = new CheckBox { Content = LocalizationService.T("RaModeHardcore"), Foreground = StormThemeBrushes.PrimaryText, Margin = new Thickness(0, 0, 16, 0) };
        _unofficialCheck = new CheckBox { Content = LocalizationService.T("RaUnofficialCheck"), Foreground = StormThemeBrushes.PrimaryText, Margin = new Thickness(0, 0, 16, 0) };
        _encoreCheck = new CheckBox { Content = LocalizationService.T("RaEncoreCheck"), Foreground = StormThemeBrushes.PrimaryText };

        _hardcoreCheck.IsCheckedChanged += (_, _) =>
        {
            if (_suppressChecks) return;
            bool want = _hardcoreCheck.IsChecked == true;
            StormSaturnUiState.Instance.RequestToggleHardcoreMode(want, () => Dispatcher.UIThread.Post(RefreshData));
        };
        _unofficialCheck.IsCheckedChanged += (_, _) =>
        {
            if (_suppressChecks) return;
            StormSaturnUiState.Instance.Settings.RaUnofficialEnabled = _unofficialCheck.IsChecked == true;
            StormSaturnUiState.Instance.SaveSettings(notify: true);
            StormSaturnUiState.Instance.Emulator.RefreshRaRuntimeRules();
            RefreshData();
        };
        _encoreCheck.IsCheckedChanged += (_, _) =>
        {
            if (_suppressChecks) return;
            StormSaturnUiState.Instance.Settings.RaEncoreEnabled = _encoreCheck.IsChecked == true;
            StormSaturnUiState.Instance.SaveSettings(notify: true);
            StormSaturnUiState.Instance.Emulator.RefreshRaRuntimeRules();
            RefreshData();
        };

        hStack.Children.Add(new WrapPanel
        {
            Orientation = Orientation.Horizontal,
            Margin = new Thickness(0, 2, 0, 0),
            Children = { _hardcoreCheck, _unofficialCheck, _encoreCheck }
        });

        headerCard.Content = hStack;
        Children.Add(headerCard);

        var scroll = new ScrollViewer { Content = _achList, Padding = new Thickness(0, 0, 10, 14) };
        Children.Add(scroll);
        Grid.SetRow(scroll, 1);

        StormSaturnUiState.Instance.SettingsSaved += () => Dispatcher.UIThread.Post(RefreshData);
        LocalizationService.LanguageChanged += _ => Dispatcher.UIThread.Post(RefreshData);
        StormThemeBrushes.BindTheme(this, RefreshData);
        RefreshData();
    }

    public void RefreshData()
    {
        var s = StormSaturnUiState.Instance.Settings;
        var ra = StormSaturnUiState.Instance.RetroAchievements;

        _titleText.Text = LocalizationService.T("RaViewTitle");
        _titleText.Foreground = StormThemeBrushes.Accent;
        _testBtnLbl.Text = LocalizationService.T("RaTestConn");
        _refBtnLbl.Text = LocalizationService.T("RaRefreshProfile");
        _syncBtnLbl.Text = LocalizationService.T("RaFlushQueue");
        _accBtnLbl.Text = LocalizationService.T("RaAccountSettings");

        _suppressChecks = true;
        _hardcoreCheck.Content = LocalizationService.T("RaModeHardcore");
        _hardcoreCheck.IsChecked = s.RetroAchievementsHardcoreMode;
        _hardcoreCheck.Foreground = StormThemeBrushes.PrimaryText;
        _unofficialCheck.Content = LocalizationService.T("RaUnofficialCheck");
        _unofficialCheck.IsChecked = s.RaUnofficialEnabled;
        _unofficialCheck.Foreground = StormThemeBrushes.PrimaryText;
        _encoreCheck.Content = LocalizationService.T("RaEncoreCheck");
        _encoreCheck.IsChecked = s.RaEncoreEnabled;
        _encoreCheck.Foreground = StormThemeBrushes.PrimaryText;
        _suppressChecks = false;

        string modeActive = ra.IsLoggedIn
            ? (ra.IsHardcoreMode ? "HARDCORE" : "CASUAL")
            : (s.RetroAchievementsHardcoreMode ? "HARDCORE" : "CASUAL");
        _profileSummary.Text = ra.IsLoggedIn
            ? LocalizationService.F("RaSignedInSummary", ra.Username, ra.Points, ra.SoftcorePoints, ra.Rank, modeActive)
            : LocalizationService.F("RaNotSignedInSummary", modeActive);
        _profileSummary.Foreground = StormThemeBrushes.PrimaryText;

        string unofficialStr = s.RaUnofficialEnabled ? LocalizationService.T("StateOnCasual") : LocalizationService.T("StateOff");
        string encoreStr = s.RaEncoreEnabled ? LocalizationService.T("StateOn") : LocalizationService.T("StateOff");
        _statusLine.Text = LocalizationService.F("RaStatusLineFmt", RetroAchievementsService.BuildUserAgent(), ra.PendingOfflineCount, unofficialStr, encoreStr);
        _statusLine.Foreground = StormThemeBrushes.SecondaryText;

        _achList.Children.Clear();
        var session = ra.ActiveSession;
        if (session == null)
        {
            _achList.Children.Add(new AuroraGlassCard
            {
                Padding = new Thickness(18),
                Content = new TextBlock { Text = LocalizationService.T("RaEmptyHint"), FontSize = 12.5, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap }
            });
            return;
        }

        _achList.Children.Add(new TextBlock
        {
            Text = LocalizationService.F("RaSessionProgressFmt", session.GameTitle, session.UnlockedCount, session.TotalCount, session.EarnedPoints, session.TotalPoints),
            FontSize = 15,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.PrimaryText,
            Margin = new Thickness(0, 4)
        });

        string ptsLabel = LocalizationService.T("RaPointsShort");
        foreach (var a in session.Achievements)
        {
            bool unlocked = a.Unlocked || a.UnlockedHardcore;
            _achList.Children.Add(new Border
            {
                Padding = new Thickness(12, 8),
                CornerRadius = new CornerRadius(10),
                Background = StormThemeBrushes.RowSurface,
                BorderBrush = unlocked ? new SolidColorBrush(Color.Parse("#FACC15")) : StormThemeBrushes.SubtleBorder,
                BorderThickness = new Thickness(unlocked ? 1.5 : 1),
                Child = new Grid
                {
                    ColumnDefinitions = new ColumnDefinitions("Auto,*,Auto"),
                    ColumnSpacing = 10,
                    Children =
                    {
                        new AuroraVectorIcon { Kind = unlocked ? AuroraIconKind.TrophyCrown : AuroraIconKind.LockHardcore, Size = 18, VerticalAlignment = VerticalAlignment.Center },
                        AssignCol(new StackPanel
                        {
                            Spacing = 2,
                            Children =
                            {
                                new TextBlock { Text = a.Title, FontSize = 13, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.PrimaryText },
                                new TextBlock { Text = a.Description, FontSize = 11.5, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap }
                            }
                        }, 1),
                        AssignCol(new TextBlock { Text = $"{a.Points} {ptsLabel}", FontSize = 12, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.Accent, VerticalAlignment = VerticalAlignment.Center }, 2)
                    }
                }
            });
        }
    }

    private static Control AssignCol(Control c, int col) { Grid.SetColumn(c, col); return c; }

    private static (Button Btn, TextBlock Label) MakeBtn(string text, Action act)
    {
        var lbl = new TextBlock { Text = text, FontSize = 11.5, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center };
        var b = new AuroraVolumetricButton { Height = 32, Padding = new Thickness(12, 0), Margin = new Thickness(0, 0, 8, 4), Content = lbl };
        b.Click += (_, _) => act();
        return (b, lbl);
    }
}
