#!/data/data/com.termux/files/usr/bin/bash
set -e

echo "===== VOICE10 ULTIMATE BASE UPGRADE ====="

git switch voiceaccev5
git pull --rebase origin voiceaccev5

python3 - <<'PY'
from pathlib import Path

p = Path("app/src/main/java/com/voice10/agent/GeminiAgent.kt")
s = p.read_text()

anchor = "            ERROR RECOVERY RULES:\n"

youtube = """            YOUTUBE PLAYBACK RULES:
            - If the user says play, chalao, lagao, or सुनाओ, search YouTube first.
            - After results appear, inspect the new screen and tap the first relevant video or song.
            - Searching is NOT playing. Never say done merely because results appeared.
            - Verify that the selected video/song has opened or playback has started.
            - If a result is unsuitable, choose another relevant visible result.

            VOICE ACCESS STYLE CONTROL:
            - Understand Hindi, Hinglish and natural conversational commands.
            - For commands like show numbers, use the numbers action.
            - For commands like click number 3, use clicknum with n=3.
            - Use screen labels with click before guessing coordinates.
            - Use tap coordinates only when the screen provides coordinates.
            - Understand back, home, recents, notifications and quick settings.
            - For scrolling, use the scroll action in the requested direction.
            - Never claim a phone action succeeded without checking the screen.

"""

if "YOUTUBE PLAYBACK RULES:" not in s:
    if anchor not in s:
        raise SystemExit("GeminiAgent anchor missing; stopped safely.")
    s = s.replace(anchor, youtube + anchor, 1)

old = 'return JSONObject().put("done", true).put("reply", "HTTP $code: ${response.take(180)}")'
new = 'return JSONObject().put("done", true).put("error", true).put("reply", "HTTP $code: ${response.take(180)}")'

if old in s:
    s = s.replace(old, new, 1)

p.write_text(s)
print("GeminiAgent: YouTube + Voice Access rules + HTTP error fix")

p = Path("app/src/main/java/com/voice10/agent/ActionExecutor.kt")
s = p.read_text()

old = '''            "doubleclick" -> {
                val x = w / 2; val y = h / 2
                acc.tap(x, y); Thread.sleep(80); acc.tap(x, y)
                "Double clicked"
            }
            "longclick" -> { acc.longClick(w / 2, h / 2); "Long clicked" }
'''

new = '''            "doubleclick" -> {
                val x = step.optDouble("x", w / 2.0).toFloat()
                val y = step.optDouble("y", h / 2.0).toFloat()
                acc.tap(x, y)
                Thread.sleep(100)
                acc.tap(x, y)
                "Double clicked at ($x,$y)"
            }
            "longclick" -> {
                val x = step.optDouble("x", w / 2.0).toFloat()
                val y = step.optDouble("y", h / 2.0).toFloat()
                acc.longClick(x, y)
                "Long clicked at ($x,$y)"
            }
'''

if old not in s:
    raise SystemExit("ActionExecutor click section not found; stopped safely.")

s = s.replace(old, new, 1)
p.write_text(s)
print("ActionExecutor: coordinate-aware double/long click")
PY

git diff --check

git add \
 app/src/main/java/com/voice10/agent/GeminiAgent.kt \
 app/src/main/java/com/voice10/agent/ActionExecutor.kt

git commit -m "Upgrade Voice10 voice control and YouTube playback"
git push origin voiceaccev5

echo
echo "===== PUSH SUCCESSFUL ====="
echo "GitHub Actions build check:"
echo "https://github.com/personalapp943-byte/Voice10/actions"
