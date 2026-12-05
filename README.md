# 🎯 MarkedForDeath with Imposter

![icon](https://cdn.modrinth.com/data/5JiIhUJr/03f25ab51aa4012a107fc1b9040ac7b3c2248d25.png)

A fast-paced Minecraft minigame where a **Runner** must complete a deadly task while **Guardians** try to stop them — but one Guardian is secretly an **Imposter** working against the team!

> 💡 **Inspiration:** This plugin's core concept was inspired by [this YouTube video by @goktugv](https://www.youtube.com/watch?v=pu6y3JsuD1w).

---

## 🎭 Roles

| Role | Goal | Team |
|------|------|------|
| 🏃 **Runner** | Complete the assigned death task | Runner + Imposter |
| 🛡️ **Guardian** | Prevent the Runner from completing the task | Guardians |
| 🕵️ **Imposter** | Secretly help the Runner succeed | Runner + Imposter |

> With only 2 players online, the game runs without an Imposter (Runner vs Guardian).

---

## 🎮 Game Flow

```
1. Admin runs /mfd start
2. Roles are assigned — Imposter is revealed privately via title screen (and via chat if enabled, as a backup in case the title is missed while AFK)
3. Runner punches a player to start the countdown
4. Runner tries to die in the specific way shown on their action bar
5. Guardians (and secretly the Imposter) react accordingly
6. Game ends when: Runner completes the task / Runner dies the wrong way / 
   A Guardian kills the Runner / Time runs out
```

Until the Runner punches someone, no player can place blocks or cast a fishing rod (or use any other right-click item interaction — pearls, splash potions, buckets, food, etc. — or throw a projectile), preventing pre-round trap setups. This is on by default and can be turned off via `restrict-actions-before-touch`.

### Winning Conditions
| Condition | Winner |
|-----------|--------|
| Runner dies the correct way | ✅ Runner + Imposter |
| A Guardian kills the Runner | ✅ Runner + Imposter |
| Runner dies the wrong way | ✅ Guardians |
| Timer runs out | ✅ Guardians |

---

## 📋 Tasks

| Task | Default |
|------|---------|
| 🔥 Lava Death | ✅ |
| 💧 Drowning | ✅ |
| 🟠 Magma Block | ✅ |
| 💥 Creeper | ✅ |
| 🪨 Suffocation | ✅ |
| 🏹 Skeleton | ✅ |
| 🧟 Zombie | ✅ |
| 🕷️ Spider | ✅ |
| ⚙️ Iron Golem | ✅ |
| 🪂 Fall Damage | ✅ |
| 🌵 Cactus | ✅ |
| 🍓 Berry Bush | ✅ |
| ⚒️ Anvil | ❌ |
| ⚡ Lightning | ❌ |
| 💀 Wither Effect | ❌ |

---

## 🎮 Commands

### `/mfd` (alias: `/markedfordeath`) — Permission: `markedfordeath.admin`

| Command | Description |
|---------|-------------|
| `/mfd start` | Start a new game |
| `/mfd stop` | Force stop the current game |
| `/mfd reload` | Reload config and language files |
| `/mfd selectrunner <player>` | Manually assign the Runner |
| `/mfd selectrunnergui` | Pick the Runner from player heads |
| `/mfd selecttask <task\|random>` | Pick the next match's task (one-time) |
| `/mfd selecttaskgui` | Pick the next match's task from a menu |
| `/mfd versions` | Show players' client versions (ViaVersion) |
| `/mfd statsreset <player\|all>` | Reset player statistics |
| `/mfdhistoryclear` (or `/mfd historyclear`) | Clear the whole match history (with confirmation) |
| `/mfd help` | Show all commands |
| `/mfd kiteditgui` | Open the kit editor GUI |

> Only one admin can use the task / runner selection menu at a time — others see who is currently selecting.

### Match History & Stats — Permission: `markedfordeath.history` (everyone by default)

| Command | Description |
|---------|-------------|
| `/mfdhistory` (or `/mfd history`) | Past matches with player heads, roles, task, result, start/end time |
| `/mfd stats` | Per-player statistics (wins, matches, per role) |

> The `/mfdhistory` line in the end-of-match summary is clickable.

### Kit Editing — Permission: `markedfordeath.kitedit`

| Command | Description |
|---------|-------------|
| `/kitedit <runner\|guardians\|imposter>` | Enter kit edit mode (text-based) |
| `/kitedit leave` | Save and exit edit mode |
| `/kiteditgui` | Open the kit editor GUI |

> Two players can edit different kits simultaneously. The same kit cannot be edited by two people at once.

> If you disconnect while editing, your kit is saved automatically.

> Kit definitions live in `kits.yml` and are updated live whenever a kit is saved from `/kitedit` or the GUI — no restart required.

---

## ✨ New in 1.3

- 📜 **Match history** (`/mfdhistory`) — every match is saved with player heads (skins work for cracked players too), roles, task, result and start/end time
- 📊 **Player statistics** with reset
- 🔐 Match data is stored **encrypted** (AES-256-GCM, SQLite) and can't be edited by hand; kits stay in `kits.yml`
- 🌍 **Per-player language** — every message follows the player's own client language (English & Turkish included)
- 🎯 Choose the next match's **task** or **Runner** by command or menu
- ✅ All confirmation screens: the confirm button is gray with a live countdown, turns green after 3 seconds
- 🔊 Short XP sound on successful actions
- 🔁 If the Runner dies before hitting anyone, they instantly respawn where they died
- ⚡ The game starts instantly when the Runner hits a player
- 🛡️ **Anti-dupe:** players can't stash kit items in chests, ender chests, shulkers, item frames etc. during a game; dropped kit items and placed blocks are cleaned up after the match
- 🔒 Kit edit mode: items can't be dropped, stored or taken out
- 👻 Ghost-menu protection for clients that close menus without telling the server
- 🔤 Font option: normal (default) or small caps (`ui.small-caps`)
- ⏱️ Configurable spectate time after a match (`game.end-spectate-seconds`)
- 🔌 ViaVersion / ViaBackwards support
- Many fixes and optimizations

---

## 🔧 Requirements

- **Minecraft**: 1.17 – 26.3 (Spigot/Paper/Purpur)
- **Java**: 16+ (whatever your server version needs)
- **Dependencies**: None (ViaVersion / ViaBackwards optional)

---

## 🔔 Update Checker
Version check feature notifies every admin/OPerator player on join. Can be disabled from `update-checker.enabled` in `config.yml`.

## 🔄 Config Auto-Update
Plugin updates never wipe your `config.yml` — old settings are kept automatically.

---

## 💬 Support & Feedback

For any questions, suggestions, or bug reports, feel free to reach out on Discord:
[@extez610](https://discord.com/users/1348670674574512160)

## 🇹🇷 Türkçe Özet

### 🎭 Roller

| Rol | Amaç | Takım |
|------|------|------|
| 🏃 **Runner** | Verilen ölüm görevini tamamlamak | Runner + Hain |
| 🛡️ **Koruyucu** | Runner'ın görevi tamamlamasını engellemek | Koruyucular |
| 🕵️ **Hain** | Runner'a gizlice yardım etmek | Runner + Hain |

> Sadece 2 oyuncu çevrimiçiyse oyun Hain olmadan oynanır (Runner vs Koruyucu).

### 🎮 Oyun Akışı

```
1. Yetkili /mfd start komutunu çalıştırır
2. Roller dağıtılır — Hain, title ekranıyla gizlice kendisine bildirilir (AFK olup title'ı kaçırma ihtimaline karşı, ayarlıysa chat üzerinden de bildirilir)
3. Runner, oyunu başlatmak için bir oyuncuya vurur
4. Runner, action bar'da gösterilen şekilde ölmeye çalışır
5. Koruyucular (ve gizlice Hain) buna göre hareket eder
6. Oyun şu durumlarda biter: Runner görevi tamamlar / Runner yanlış şekilde ölür /
   Bir Koruyucu Runner'ı öldürür / Süre dolar
```

Runner birine vurana kadar hiçbir oyuncu blok koyamaz, olta atamaz (ya da pearl, iksir, kova, yemek gibi başka bir sağ tık eşya etkileşimi yapamaz) veya mermi/varlık fırlatamaz; bu, önceden tuzak kurulmasını engeller. Varsayılan olarak açıktır, `restrict-actions-before-touch` ile kapatılabilir.

**Kazanma Koşulları**

| Durum | Kazanan |
|-----------|--------|
| Runner doğru şekilde ölür | ✅ Runner + Hain |
| Bir Koruyucu Runner'ı öldürür | ✅ Runner + Hain |
| Runner yanlış şekilde ölür | ✅ Koruyucular |
| Süre dolar | ✅ Koruyucular |

### 📋 Görevler

| 🔥 | 💧 | 🟠 | 💥 | 🪨 |
|---|---|---|---|---|
| Lavda Ölüm | Boğulma | Magma Bloğu | Creeper | Sıkışma |
| ✅ | ✅ | ✅ | ✅ | ✅ |

| 🏹 | 🧟 | 🕷️ | ⚙️ | 🪂 |
|---|---|---|---|---|
| İskelet | Zombi | Örümcek | Demir Golem | Düşme Hasarı |
| ✅ | ✅ | ✅ | ✅ | ✅ |

| 🌵 | 🍓 | ⚒️ | ⚡ | 💀 |
|---|---|---|---|---|
| Kaktüs | Meyve Çalısı | Örs | Yıldırım | Solma Etkisi |
| ✅ | ✅ | ❌ | ❌ | ❌ |

---

### ✨ 1.3 ile Gelenler

- 📜 **Maç geçmişi** (`/mfdhistory`) — her maç oyuncu kafaları (crack oyuncularda da skin), roller, görev, sonuç ve başlangıç/bitiş saatiyle kaydedilir
- 📊 Sıfırlanabilir **oyuncu istatistikleri** (`/mfd stats`, `/mfd statsreset`)
- 🔐 Maç verileri **şifreli** (AES-256-GCM, SQLite) saklanır, elle düzenlenemez; kitler yine `kits.yml`'de
- 🌍 **Oyuncuya özel dil** — mesajlar oyuncunun istemci diline göre gelir (Türkçe & İngilizce dahil)
- 🎯 Sonraki maçın **görevini** veya **Runner**'ını komutla ya da menüyle seç (`/mfd selecttask`, `/mfd selecttaskgui`, `/mfd selectrunnergui`)
- ✅ Tüm onay ekranlarında onay butonu önce gri ve canlı sayaçlı, 3 saniye sonra yeşil
- 🔊 Başarılı işlemlerde kısa XP sesi
- 🔁 Runner kimseye vurmadan ölürse öldüğü yerde anında yeniden doğar
- ⚡ Runner birine vurduğu an oyun başlar
- 🛡️ **Dupe koruması:** oyun sırasında kit eşyaları sandığa, ender sandığına, shulker'a, eşya çerçevesine vb. konamaz; yere atılan eşyalar ve konan bloklar maç sonunda temizlenir
- 🔒 Kit düzenlerken eşya atılamaz, saklanamaz, dışarı çıkarılamaz
- 👻 Menüyü sunucuya haber vermeden kapatan istemcilere karşı koruma
- 🔤 Font ayarı: normal (varsayılan) veya small caps (`ui.small-caps`)
- ⏱️ Maç sonu izleyici kalma süresi ayarlanabilir (`game.end-spectate-seconds`)
- 🔌 ViaVersion / ViaBackwards desteği
- **Desteklenen sürümler:** 1.17 – 26.3 (Spigot/Paper/Purpur)

### 🔔 Güncelleme Kontrolü
Versiyon kontrol işlevi her yetkili birisinin girişinde bilgilendirir. `config.yml`'de `update-checker.enabled` kısmından kapatılabilir.

### 🔄 Config Otomatik Güncelleme
Eklenti güncellemelerinde `config.yml`'iniz silinmez — eski ayarlarınız otomatik korunur.

---
## 💬 Destek & Geri Bildirim

Herhangi bir soru, öneri veya hata bildirimi için Discord üzerinden ulaşabilirsiniz:
[@extez610](https://discord.com/users/1348670674574512160)