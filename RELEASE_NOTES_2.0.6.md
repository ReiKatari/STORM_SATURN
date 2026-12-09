# STORM SATURN 2.0.6

## Русский (RU)
- **Плавный звук при перемотке и ускорении (E242):** реализован стереоалгоритм WSOLA с окном Ханна и поиском фазовой корреляции для сохранения высоты тона на скоростях 1.03x-4.0x, плавное затухание за 128 отсчетов при >4.0x и чистое глушение/сброс аудиобуфера при обратной перемотке.
- **Плавное возобновление Oboe:** исключены щелчки при паузе, возобновлении и выходе из перемотки.

## English (EN)
- **Smooth Rewind Mute/Flush & WSOLA Fast-Forward Audio (E242):** added pitch-preserving stereo WSOLA time-scaling with Hann crossfade and phase correlation search for 1.03x-4.0x fast-forward, smooth 128-frame fade-out above 4.0x, and clean ring flush/mute during rewind.
- **Click-Free Oboe Transitions:** added 128-frame gain ramping across pause, unpause, and rewind resume.

## Español (ES)
- **Audio fluido en avance rápido y rebobinado (E242):** compresión temporal estéreo WSOLA con ventana Hann para 1.03x-4.0x sin alterar el tono, atenuación suave por encima de 4.0x y silenciamiento limpio al rebobinar.
- **Transiciones sin chasquidos en Oboe:** rampa de ganancia de 128 fotogramas al pausar y reanudar.

## Français (FR)
- **Audio fluide en avance rapide et rembobinage (E242) :** étirement temporel stéréo WSOLA avec fenêtre de Hann pour 1.03x-4.0x sans changement de hauteur, fondu doux au-delà de 4.0x et purge propre lors du rembobinage.
- **Transitions Oboe sans clics :** rampe de gain sur 128 trames à la mise en pause et à la reprise.

## Deutsch (DE)
- **Flüssiges Audio bei Schnellvorlauf und Rücklauf (E242):** tonhöhenerhaltendes Stereo-WSOLA-Time-Scaling mit Hann-Überblendung für 1.03x-4.0x, weiche 128-Frame-Abblendung über 4.0x und saubere Pufferleerung beim Zurückspulen.
- **Klickfreie Oboe-Übergänge:** sanfte 128-Frame-Pegelrampe bei Pause und Fortsetzung.

## Italiano (IT)
- **Audio fluido in avanzamento rapido e riavvolgimento (E242):** time-scaling stereo WSOLA con finestra di Hann per 1.03x-4.0x a intonazione invariata, dissolvenza morbida oltre 4.0x e azzeramento pulito del buffer durante il riavvolgimento.
- **Transizioni Oboe senza clic:** rampa di guadagno su 128 frame alla pausa e alla ripresa.

## Português (Brasil) (PT-BR)
- **Áudio suave em avanço rápido e retrocesso (E242):** time-scaling estéreo WSOLA com janela de Hann para 1.03x-4.0x preservando o tom, atenuação suave acima de 4.0x e limpeza silenciosa do buffer ao retroceder.
- **Transições Oboe sem estalos:** rampa de ganho de 128 quadros ao pausar e retomar.

## Bahasa Indonesia (ID)
- **Audio halus saat percepatan dan mundur (E242):** penskalaan waktu stereo WSOLA dengan jendela Hann untuk 1.03x-4.0x tanpa mengubah nada, redup halus di atas 4.0x, serta pembilasan buffer bersih saat mundur.
- **Transisi Oboe bebas klik:** rampa penguatan 128 bingkai saat jeda dan lanjut.

## 日本語 (JA)
- **早送り・巻き戻し時の滑らかな音声制御 (E242):** 1.03x-4.0xで音程を保つステレオWSOLA時間圧縮、4.0x超の128フレーム滑らかフェードアウト、巻き戻し時のリングバッファ消去と無音化を実装しました。
- **クリック音のないOboe遷移:** 一時停止と再開時に128フレームのゲインランプを適用しました。

## 한국어 (KO)
- **되감기 및 빨리감기 오디오 부드러운 전환 (E242):** 1.03x-4.0x 배속에서 음높이를 유지하는 스테레오 WSOLA 타임 스케일링, 4.0x 초과 시 128프레임 페이드아웃, 되감기 중 버퍼 초기화 및 음소거를 구현했습니다.
- **클릭 잡음 없는 Oboe 전환:** 일시 정지 및 재개 시 128프레임 게인 램프를 적용했습니다.

## 简体中文 (ZH-Hans)
- **快进与倒带平滑音频处理 (E242):** 在 1.03x-4.0x 快进下采用带汉宁窗的立体声 WSOLA 变调保音时间压缩，超过 4.0x 时 128 帧平滑淡出，倒带时清洁清空并静音环形缓冲区。
- **无爆音 Oboe 切换:** 暂停与恢复播放时应用 128 帧平滑增益斜坡。

## हिन्दी (HI)
- **रिवाइंड और फास्ट-फॉरवर्ड स्मूथ ऑडियो (E242):** 1.03x-4.0x गति पर पिच सुरक्षित रखने के लिए हैन क्रॉसफ़ेड के साथ स्टीरियो WSOLA टाइम-स्केलिंग, 4.0x से ऊपर 128-फ्रेम स्मूथ फ़ेड-आउट और रिवाइंड के दौरान साफ बफर फ़्लश जोड़ा गया।
- **क्लिक-मुक्त Oboe ट्रांज़िशन:** पॉज़ और फिर से शुरू करने पर 128-फ्रेम गेन रैंप लागू किया गया।
