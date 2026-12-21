# Statistics

Fabric 26.3 · Java 25 · Fabric API · Vanilib 1.0.3

Click the Statistics icon on the main menu, press **K** or select **Statistics** in the pause menu.

The current or most recently played world opens automatically. If you have several worlds or servers, click the name at the top to switch. In **Items**, click a column icon to sort by that statistic.

## Link your account

1. Open **Settings** and click **Link Account**.
2. Sign in to Choculaterie and click **Approve**.
3. Open **Statistics** on your profile.

If the browser does not open, click **Copy URL**. If linking stalls after approval, expand **Statistics Key (manual fallback)** in the browser, copy the key, paste it in Settings and click **Apply**. Keep the key private.

Only you can see your statistics. Linking syncs your full history, including world and server names, visit times and Minecraft counters. Unlinking keeps your history.

## Play time

Statistics starts counting when you install the mod. Pausing a singleplayer world stops the timer. Idle time counts.

History is kept per Minecraft installation, not per account. Singleplayer worlds are matched by save folder and seed, so a world synced between computers (for example with Save Manager) adds up, while unrelated worlds that share a folder name stay separate. Servers are matched by address. Once linked, playtime from your other computers appears in game under the same world or server. Minecraft counters use the latest values sent by the server.

Your history is saved every 30 seconds and when you disconnect. Keep the files in `config/statistics` private.

## Build

Publish Vanilib to Maven Local, then run `./gradlew build`.
