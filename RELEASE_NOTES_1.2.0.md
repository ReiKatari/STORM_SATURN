# STORM SATURN 1.2.0

## Русский
- **STORM GAMES WORLD (100% единый вид с STORM DS и STORM GBCA)**: переработанное окно каталога на Android и Windows с вкладками `Sega Saturn`, `Переводы` и `Обновления (N)`, шапкой с кнопкой обновления, нижней круглой кнопкой «Назад», выровненной таблицей всех полей карточки (`Регион`, `Версия`, `Кодовое имя`, `Title ID`, `Переводчик`, `Версия перевода`, `Размер файла`) и раскрываемыми примечаниями STORM TEAM.
- **Точный статус «Установлена» по версии с сайта**: статус сопоставляется строго 1-к-1 по конкретной версии, региону и локализации (если на сайте 3 версии игры, а на устройстве одна, отметка «Установлена» ставится только на одну подходящую версию).
- **Проверка обновлений по версии сайта и замена без переименования**: сравнение версий переводов и игр (например, `1.4 -> 1.5`) гарантированно показывает доступное обновление; при обновлении старый файл удаляется (без переименования), а новый сохраняется под своим чистым именем (без суффикса `_updated`) с переносом сохранений, состояний, обложек и настроек.
- **Обложки строго по региону игры**: обновлены `BoxArtRepository` (Android) и `SaturnLibraryService` / `SgwStoreService` (Windows) для подбора и кеширования обложек Sega Saturn по региону (`USA`, `Europe`, `Japan`, `World` и др.), а загрузка обложек в STORM GAMES WORLD теперь использует Smart DNS без необходимости VPN.
- **Главный экран как в STORM DS**: добавлен быстрый индекс-переход справа по символам (`#`), цифрам (`0-9`) и буквам (`A-Z`, `А-Я`) в портретном и альбомном режимах, счётчик обновлений на кнопке STORM GAMES WORLD, информационный баннер обновлений и единые плашки `ОБН` / `РУС` на карточках и строках игр.
- **Закрепление ориентации экрана**: в `Настройки -> Основные -> Внешний вид` добавлен параметр `Ориентация экрана` (`Автоматически`, `Вертикальный (портретный)`, `Горизонтальный (альбомный)`), фиксирующий выбранную ориентацию во всём приложении и во время эмуляции.

## English
- **STORM GAMES WORLD (100% parity with STORM DS & STORM GBCA)**: redesigned Android and Windows catalog window with `Sega Saturn`, `Translations`, and `Updates (N)` tabs, unified header/refresh bar, centered circular Back button, aligned 2-column metadata table (`Region`, `Version`, `Code name`, `Title ID`, `Translator`, `Translation version`, `File size`), and collapsible STORM TEAM translation notes.
- **Exact per-edition Installed status**: strict 1-to-1 matching by site version, region, and translation edition (when the site lists 3 versions and the device has 1, only that single matching edition shows `Installed`).
- **Site-version update detection & no-rename replacement**: compares game and translation versions accurately (such as `1.4 -> 1.5`); updating deletes the old ROM file without renaming it and saves the new ROM under its exact clean filename (no `_updated` suffix) while migrating saves, states, covers, and settings.
- **Region-matched cover art**: upgraded Android `BoxArtRepository` and Windows `SaturnLibraryService` / `SgwStoreService` to resolve and cache covers strictly matching each game's region (`USA`, `Europe`, `Japan`, `World`, etc.), with Smart DNS cover loading inside STORM GAMES WORLD.
- **STORM DS-grade main library screen**: right-side fast-jump index bar for symbols (`#`), digits (`0-9`), and letters (`A-Z`, Cyrillic) in both portrait and landscape modes, SGW update counter badge in the header, dismissible update banner, and unified `UPD` / `RUS` card and list pills.
- **Permanent screen orientation lock**: added `Screen orientation` (`Automatic`, `Vertical (Portrait)`, `Horizontal (Landscape)`) in `Settings -> General -> Appearance`, locking orientation across the entire app and emulation sessions.

## Deutsch
- **STORM GAMES WORLD (100% einheitlich mit STORM DS & STORM GBCA)**: ueberarbeitetes Katalogfenster fuer Android und Windows mit Tabs `Sega Saturn`, `Uebersetzungen` und `Updates (N)`, zweispaltiger Metadatentabelle und ausklappbaren STORM TEAM Hinweisen.
- **Genauer Installationsstatus pro Version**: strikte 1-zu-1-Zuordnung nach Version, Region und Uebersetzung (nur die exakt passende Ausgabe wird als `Installiert` markiert).
- **Versionspruefung und Ersetzen ohne Umbenennung**: prueft Spiel- und Uebersetzungsversionen (z. B. `1.4 -> 1.5`), loescht die alte Datei ohne Umbenennung und speichert die neue Datei unter dem Originalnamen ohne `_updated`-Zusatz.
- **Cover nach Spielregion**: regionale Sega-Saturn-Coverauswahl (`USA`, `Europe`, `Japan`, `World`) in Bibliothek und STORM GAMES WORLD mit Smart DNS.
- **Hauptbildschirm wie STORM DS**: rechter Schnellzugriff fuer Symbole (`#`), Ziffern (`0-9`) und Buchstaben im Hoch- und Querformat sowie einheitliche Info-Badges.
- **Bildschirmausrichtung fixieren**: neue Einstellung `Bildschirmausrichtung` (`Automatisch`, `Vertikal`, `Horizontal`) unter `Einstellungen -> Allgemein`.

## Español
- **STORM GAMES WORLD (100% identico a STORM DS y STORM GBCA)**: ventana de catalogo renovada en Android y Windows con pestanas `Sega Saturn`, `Traducciones` y `Actualizaciones (N)`, tabla de metadatos alineada y notas desplegables de STORM TEAM.
- **Estado Instalada exacto por version**: coincidencia estricta 1-a-1 por version, region y traduccion (si hay 3 versiones en la web y 1 en el dispositivo, solo la coincidente aparece como `Instalada`).
- **Comprobacion de versiones y reemplazo sin renombrar**: detecta actualizaciones como `1.4 -> 1.5`, elimina el archivo antiguo sin renombrarlo y guarda el nuevo sin sufijo `_updated`, migrando partidas y estados.
- **Caratulas por region del juego**: seleccion regional (`USA`, `Europe`, `Japan`, `World`) en la biblioteca y en STORM GAMES WORLD con Smart DNS.
- **Pantalla principal igual a STORM DS**: barra derecha de salto rapido por simbolos (`#`), digitos (`0-9`) y letras en vertical y horizontal, con insignias unificadas.
- **Bloqueo permanente de orientacion**: nueva opcion `Orientacion de pantalla` (`Automatico`, `Vertical`, `Horizontal`) en `Ajustes -> General`.

## Français
- **STORM GAMES WORLD (100% identique a STORM DS et STORM GBCA)** : fenetre de catalogue unifiee sur Android et Windows avec onglets `Sega Saturn`, `Traductions` et `Mises a jour (N)`, tableau de metadonnees aligne et notes STORM TEAM depliables.
- **Statut Installee exact par version** : correspondance stricte 1-a-1 par version, region et traduction (seule l'edition exacte presente sur l'appareil affiche `Installee`).
- **Verification de version et remplacement sans renommage** : detecte les mises a jour (ex. `1.4 -> 1.5`), supprime l'ancien fichier sans le renommer et enregistre le nouveau sous son nom propre (sans `_updated`) avec migration des sauvegardes.
- **Jaquettes selon la region du jeu** : selection regionale (`USA`, `Europe`, `Japan`, `World`) dans la bibliotheque et dans STORM GAMES WORLD via Smart DNS.
- **Ecran principal identique a STORM DS** : barre d'acces rapide a droite par symboles (`#`), chiffres (`0-9`) et lettres en portrait et paysage, avec badges unifies.
- **Verrouillage de l'orientation de l'ecran** : nouvelle option `Orientation de l'ecran` (`Automatique`, `Vertical`, `Horizontal`) dans `Parametres -> General`.

## Bahasa Indonesia
- **STORM GAMES WORLD (100% seragam dengan STORM DS & STORM GBCA)**: jendela katalog Android dan Windows diperbarui dengan tab `Sega Saturn`, `Terjemahan`, dan `Pembaruan (N)`, tabel metadata 2 kolom, serta catatan STORM TEAM.
- **Status Terpasang akurat per versi**: pencocokan 1-ke-1 berdasarkan versi, wilayah, dan terjemahan situs sehingga hanya versi yang cocok yang berstatus `Terpasang`.
- **Cek pembaruan versi & penggantian tanpa ubah nama**: mendeteksi pembaruan seperti `1.4 -> 1.5`, menghapus file lama tanpa mengubah namanya, dan menyimpan file baru tanpa akhiran `_updated` sambil memindahkan save.
- **Sampul sesuai wilayah game**: pemilihan sampul regional (`USA`, `Europe`, `Japan`, `World`) di perpustakaan dan STORM GAMES WORLD dengan Smart DNS.
- **Layar utama seperti STORM DS**: bilah lompat cepat kanan untuk simbol (`#`), angka (`0-9`), dan huruf pada mode potret dan lanskap.
- **Kunci orientasi layar**: pengaturan baru `Orientasi layar` (`Otomatis`, `Vertikal`, `Horizontal`) di `Pengaturan -> Umum`.

## Italiano
- **STORM GAMES WORLD (100% identico a STORM DS e STORM GBCA)**: catalogo rinnovato su Android e Windows con schede `Sega Saturn`, `Traduzioni` e `Aggiornamenti (N)`, tabella metadati a 2 colonne e note STORM TEAM espandibili.
- **Stato Installata esatto per versione**: corrispondenza 1-a-1 per versione, regione e traduzione (solo la versione corrispondente risulta `Installata`).
- **Controllo versioni e sostituzione senza rinomina**: rileva aggiornamenti come `1.4 -> 1.5`, elimina il vecchio file senza rinominarlo e salva il nuovo con il nome pulito (senza `_updated`) migrando salvataggi e stati.
- **Copertine per regione del gioco**: selezione regionale (`USA`, `Europe`, `Japan`, `World`) nella libreria e in STORM GAMES WORLD con Smart DNS.
- **Schermata principale come STORM DS**: barra laterale destra di salto rapido per simboli (`#`), cifre (`0-9`) e lettere in verticale e orizzontale con badge uniformi.
- **Blocco orientamento schermo**: nuova opzione `Orientamento schermo` (`Automatico`, `Verticale`, `Orizzontale`) in `Impostazioni -> Generali`.

## 日本語
- **STORM GAMES WORLD (STORM DS / STORM GBCA と100%統一)**: Android と Windows のカタログ画面を刷新し、`Sega Saturn`・`翻訳`・`更新 (N)` タブ、2列メタデータ表、折りたたみ可能な STORM TEAM ノートを実装しました。
- **バージョン単位の正確な導入済み判定**: サイトのバージョン・リージョン・翻訳ごとに 1対1 で照合し、一致する1バージョンのみに「導入済み」を表示します。
- **サイトバージョン比較とリネームなし更新**: 翻訳バージョン (`1.4 -> 1.5` 等) を正確に検出し、古いファイルをリネームせず削除して新しいファイルを `_updated` なしの元のファイル名で保存し、セーブとステートを移行します。
- **リージョン一致カバーアート**: ゲームのリージョン (`USA`, `Europe`, `Japan`, `World`) に合わせたカバー取得とキャッシュをライブラリと STORM GAMES WORLD (Smart DNS対応) の両方に実装しました。
- **STORM DS 準拠のメイン画面**: 縦画面・横画面の両方で右側の記号 (`#`)・数字 (`0-9`)・文字クイックジャンプバーと統一バッジを表示します。
- **画面の向き固定設定**: `設定 -> 一般` に `画面の向き` (`自動`, `縦向き`, `横向き`) を追加しました。

## Português
- **STORM GAMES WORLD (100% igual ao STORM DS e STORM GBCA)**: janela do catalogo atualizada no Android e Windows com abas `Sega Saturn`, `Traducoes` e `Atualizacoes (N)`, tabela de metadados alinhada e notas STORM TEAM expansiveis.
- **Status Instalado exato por versao**: correspondencia 1-para-1 por versao, regiao e traducao (se houver 3 versoes no site e 1 no aparelho, apenas a versao correspondente mostra `Instalado`).
- **Verificacao de versao e substituicao sem renomear**: detecta atualizacoes como `1.4 -> 1.5`, apaga o arquivo antigo sem renomear e salva o novo sem sufixo `_updated`, migrando saves e estados.
- **Capas por regiao do jogo**: selecao regional (`USA`, `Europe`, `Japan`, `World`) na biblioteca e no STORM GAMES WORLD com Smart DNS.
- **Tela principal igual ao STORM DS**: barra lateral direita de salto rapido por simbolos (`#`), digitos (`0-9`) e letras em retrato e paisagem, com selos unificados.
- **Trava permanente de orientacao**: nova opcao `Orientacao da tela` (`Automatico`, `Vertical`, `Horizontal`) em `Configuracoes -> Geral`.

## 简体中文
- **STORM GAMES WORLD (与 STORM DS / STORM GBCA 100% 统一界面)**: 全面重构 Android 与 Windows 目录窗口，统一 `Sega Saturn`、`汉化`、`更新 (N)` 标签页、双列元数据表和可展开 STORM TEAM 汉化说明。
- **按网站版本精准判定已安装状态**: 严格按版本、地区和汉化版本 1 对 1 匹配 (网站有 3 个版本而设备仅安装 1 个时，仅该匹配版本显示「已安装」)。
- **版本更新检测与无重命名替换**: 精准对比游戏与汉化版本 (例如 `1.4 -> 1.5`)；更新时直接删除旧文件而不重命名，并以原始干净文件名保存新文件 (不加 `_updated` 后缀)，同时迁移存档与即时存档。
- **按游戏地区匹配封面**: Android 与 Windows 全面按游戏地区 (`USA`、`Europe`、`Japan`、`World` 等) 匹配并缓存封面，STORM GAMES WORLD 内置 Smart DNS 封面加载。
- **与 STORM DS 一致的主界面**: 竖屏与横屏均支持右侧符号 (`#`)、数字 (`0-9`) 与字母快速跳转栏，并统一顶部更新计数与卡片标签。
- **屏幕方向永久锁定**: 在 `设置 -> 常规` 中新增 `屏幕方向` (`自动`、`竖屏`、`横屏`)，在应用和模拟器全界面生效。
