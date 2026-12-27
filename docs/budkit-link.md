# The BudKit link

How another Android app can show, and with the agreement of the user control, what BudKit knows about AirPods.

The authority is the application id followed by `.link`: `io.github.zeldarrr.budkit.link`.

## 1. Declare it

```xml
<queries>
    <package android:name="io.github.zeldarrr.budkit" />
</queries>
```

## 2. Ask the user

Start this for a result. BudKit shows the name of your app, and a switch for each thing that you ask for.

```kotlin
val request = Intent("io.github.zeldarrr.budkit.action.REQUEST_ACCESS")
    .setPackage("io.github.zeldarrr.budkit")
    .putExtra("scopes", arrayOf("status", "control"))
launcher.launch(request) // ActivityResultContracts.StartActivityForResult
```

| Scope | What it gives |
|---|---|
| `status` | connection, batteries, listening mode, surround |
| `presence` | whether they are worn, and where each bud is |
| `media` | the song in the player of BudKit |
| `control` | listening mode, surround, connection, play and pause |
| `head` | yes and no with the head, when you ask |
| `heart` | the last heart rate |

The result has the scopes that were given, in the same extra. They belong to the certificate of your app, are forgotten when it's
uninstalled, and the user can take them back. `call("access")` tells which ones you have now. Everything else throws a `SecurityException` without its scope.

## 3. Read

`contentResolver.query(uri, null, null, null, null)`, with a `ContentObserver` on the same address to know when to read again:
twice per second at most, and once for the heart rate.

| Address | Columns |
|---|---|
| `content://…link/v1/devices` | `id`, `name`, `model`, `connected`, `left`, `left_charging`, `left_current`, the same for `right`, `case` and `headphones`, `mode`, `surround`, `scene`, `worn`, `left_place`, `right_place` |
| `content://…link/v1/media` | `title`, `artist`, `album`, `playing`, `duration`, `channels`, `surround` |
| `content://…link/v1/heart` | `bpm`, `time` |

A column is null when it isn't known, or not shared. `left_current` is 0 when the level is only the last known one. `mode` is `OFF`,
`NOISE_CANCELLATION`, `TRANSPARENCY` or `ADAPTIVE`. Places are `IN_EAR`, `OUT_OF_EAR` or `IN_CASE`. New columns can be added: look
for them by name.

An app that isn't running can declare a receiver for `io.github.zeldarrr.budkit.action.CHANGED`. It's sent when AirPods connect,
disconnect, are put on or taken off, and says nothing by itself: read `devices` again.

## 4. Act

`contentResolver.call(uri, method, null, extras)`, not on the main thread. The answer has `ok`, and `error` when it didn't work.
`device` is an optional `id`: without it, it's about the ones that are connected.

| Method | Extras |
|---|---|
| `access` | none. Returns `version` and `scopes` |
| `setMode` | `mode` |
| `setSurround` | `enabled` |
| `setScene` | `scene`: `FOCUS`, `OUTSIDE`, `CINEMA` or `MUSIC`. Without it, the scene stops |
| `connect`, `disconnect` | |
| `media` | `action`: `playPause`, `play`, `pause`, `next`, `previous` |
| `awaitGesture` | `timeout` in milliseconds, 20 000 at most. Returns `gesture`: `yes`, `no` or `none` |

## Never shared

The address of the AirPods, places, recordings, the volume, and anything about the hearing aid.
