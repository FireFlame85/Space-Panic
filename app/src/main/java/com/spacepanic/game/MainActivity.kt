package com.spacepanic.game

import android.app.Activity
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject

class MainActivity : Activity() {
    private val navy = Color.rgb(7, 14, 33)
    private val panel = Color.rgb(15, 27, 52)
    private val blue = Color.rgb(54, 166, 255)
    private val orange = Color.rgb(255, 150, 58)
    private val muted = Color.rgb(155, 176, 205)
    private val handler = Handler(Looper.getMainLooper())
    private val soundscape by lazy { Soundscape() }
    private var playerName = "Kapitan"
    private var roomAddress = ""
    private var hostMode = false
    @Volatile private var localPlayerId = "captain"
    private var engine: GameEngine? = null
    private var hostRoom: HostRoom? = null
    private var client: LanClient? = null
    private var snapshot = GameSnapshot("lobby", emptyList(), emptyList(), 100, 0, 1, 0, "", "")
    private var soundEnabled = true
    private var currentPage = "home"
    private var statusText: String? = null
    private var gameRefresh: Runnable? = null
    private var indicatorAnimator: ObjectAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = navy
        window.navigationBarColor = navy
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        playerName = getPreferences(MODE_PRIVATE).getString("playerName", "Kapitan") ?: "Kapitan"
        soundEnabled = getPreferences(MODE_PRIVATE).getBoolean("sound", true)
        soundscape.setEnabled(soundEnabled)
        showHome()
    }

    override fun onBackPressed() {
        when (currentPage) {
            "game", "lobby" -> {
                disconnect()
                showHome()
            }
            "join", "settings" -> showMenu()
            "menu" -> showHome()
            else -> super.onBackPressed()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        disconnect()
        soundscape.release()
        super.onDestroy()
    }

    private fun showHome() {
        currentPage = "home"
        render { body ->
            spacer(body, 36)
            centered(body, "✦", 48, blue)
            indicatorAnimator = ObjectAnimator.ofFloat(body.getChildAt(body.childCount - 1), View.ALPHA, 0.55f, 1f)
                .apply { duration = 1_300; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE; start() }
            centered(body, "SPACE PANIC", 34, Color.WHITE, bold = true)
            centered(body, "ZAŁOGA KONTRA KOSMOS", 13, orange, bold = true)
            spacer(body, 18)
            centered(body, "Współpracuj. Naprawiaj. Przetrwaj.", 17, muted)
            centered(body, "Jeden statek. Wiele konsol. Zero czasu.", 14, muted)
            spacer(body, 32)
            button(body, "ROZPOCZNIJ MISJĘ", blue) { showMenu() }
            spacer(body, 12)
            button(body, "USTAWIENIA", panel) { showSettings() }
            spacer(body, 32)
            centered(body, "LOKALNA GRA WIELOOSOBOWA • WI-FI", 11, muted, bold = true)
        }
    }

    private fun showMenu() {
        currentPage = "menu"
        render { body ->
            topBar(body, "CENTRUM MISJI")
            panel(body) {
                label(this, "Załoga gotowa?", 23, Color.WHITE, true)
                spacer(this, 8)
                label(this, "Utwórz pokój lub dołącz do kapitana w tej samej sieci Wi-Fi.", 15, muted)
            }
            spacer(body, 10)
            button(body, "UTWÓRZ POKÓJ", orange) { createRoom() }
            spacer(body, 10)
            button(body, "DOŁĄCZ DO POKOJU", blue) { showJoin() }
            spacer(body, 10)
            button(body, "USTAWIENIA", panel) { showSettings() }
            if (!statusText.isNullOrBlank()) {
                spacer(body, 12)
                label(body, statusText!!, 14, orange)
            }
        }
    }

    private fun showJoin() {
        currentPage = "join"
        var addressInput: EditText? = null
        render { body ->
            topBar(body, "DOŁĄCZ DO ZAŁOGI")
            panel(body) {
                label(this, "Adres kapitana", 17, Color.WHITE, true)
                spacer(this, 8)
                label(this, "Na obu telefonach musi być włączone to samo Wi-Fi.", 14, muted)
                spacer(this, 14)
                addressInput = EditText(this@MainActivity).apply {
                    setSingleLine(true)
                    hint = "np. 192.168.1.24"
                    setHintTextColor(muted)
                    setTextColor(Color.WHITE)
                    textSize = 17f
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    background = rounded(panel, blue, 1)
                    inputType = android.text.InputType.TYPE_CLASS_TEXT or
                        android.text.InputType.TYPE_TEXT_VARIATION_URI
                    setText(roomAddress)
                }
                addView(addressInput, matchWrap())
            }
            spacer(body, 14)
            button(body, "POŁĄCZ", blue) {
                roomAddress = addressInput?.text?.toString()?.trim().orEmpty()
                if (roomAddress.isBlank()) {
                    statusText = "Wpisz adres IP widoczny na telefonie kapitana."
                    showJoin()
                } else connectToRoom()
            }
            spacer(body, 10)
            button(body, "WRÓĆ", panel) { showMenu() }
            if (!statusText.isNullOrBlank()) {
                spacer(body, 12)
                label(body, statusText!!, 14, orange)
            }
        }
    }

    private fun showSettings() {
        currentPage = "settings"
        var nameInput: EditText? = null
        render { body ->
            topBar(body, "USTAWIENIA")
            panel(body) {
                label(this, "Twoja nazwa", 17, Color.WHITE, true)
                spacer(this, 8)
                nameInput = EditText(this@MainActivity).apply {
                    setSingleLine(true)
                    setText(playerName)
                    setTextColor(Color.WHITE)
                    setHintTextColor(muted)
                    textSize = 17f
                    maxLines = 1
                    filters = arrayOf(android.text.InputFilter.LengthFilter(18))
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    background = rounded(panel, blue, 1)
                    hint = "Kapitan"
                }
                addView(nameInput, matchWrap())
            }
            spacer(body, 12)
            button(body, if (soundEnabled) "DŹWIĘK: WŁĄCZONY" else "DŹWIĘK: WYŁĄCZONY", panel) {
                playerName = nameInput?.text?.toString()?.trim().orEmpty().ifBlank { playerName }
                soundEnabled = !soundEnabled
                getPreferences(MODE_PRIVATE).edit().putBoolean("sound", soundEnabled).apply()
                soundscape.setEnabled(soundEnabled)
                showSettings()
            }
            spacer(body, 12)
            button(body, "ZAPISZ I WRÓĆ", blue) {
                playerName = nameInput?.text?.toString()?.trim().orEmpty().ifBlank { "Kapitan" }
                getPreferences(MODE_PRIVATE).edit().putString("playerName", playerName).apply()
                showMenu()
            }
        }
    }

    private fun createRoom() {
        disconnect()
        hostMode = true
        localPlayerId = "captain"
        engine = GameEngine(playerName)
        statusText = null
        hostRoom = HostRoom(engine!!, ::acceptSnapshot) { error ->
            runOnUiThread { statusText = error; if (currentPage == "lobby") showLobby() }
        }.also { it.start() }
        showLobby()
    }

    private fun connectToRoom() {
        disconnect()
        hostMode = false
        statusText = "Łączenie z pokojem…"
        showJoin()
        client = LanClient(
            onConnected = { id -> localPlayerId = id },
            onSnapshot = ::acceptSnapshot,
            onError = { error ->
                runOnUiThread {
                    statusText = error
                    if (currentPage != "home" && currentPage != "menu") showJoin()
                }
            }
        ).also { it.connect(roomAddress, playerName) }
    }

    private fun acceptSnapshot(updated: GameSnapshot) {
        runOnUiThread {
            val wasPlaying = snapshot.phase == "playing"
            val phaseChanged = snapshot.phase != updated.phase
            val crewChanged = snapshot.players != updated.players
            snapshot = updated
            statusText = null
            if (!wasPlaying && updated.phase == "playing") soundscape.alert()
            if (updated.phase == "playing" || updated.phase == "ended") {
                if (currentPage == "lobby" || currentPage == "join" ||
                    (updated.phase == "ended" && phaseChanged && currentPage == "game")) showGame()
            } else if ((currentPage == "lobby" && crewChanged) || currentPage == "join") {
                showLobby()
            }
            if (updated.phase == "playing") startRefreshLoop()
            else stopRefreshLoop()
        }
    }

    private fun showLobby() {
        currentPage = "lobby"
        render { body ->
            topBar(body, if (hostMode) "POKÓJ KAPITANA" else "POKÓJ ZAŁOGI")
            panel(body) {
                label(this, if (hostMode) "Twój statek czeka na załogę" else "Połączono z kapitanem", 20, Color.WHITE, true)
                spacer(this, 8)
                if (hostMode) {
                    val ip = localWifiAddress() ?: "Nie wykryto adresu Wi-Fi"
                    label(this, "Adres pokoju", 13, muted)
                    label(this, ip, 22, blue, true)
                    label(this, "Port $ROOM_PORT • podaj adres załodze", 12, muted)
                } else {
                    label(this, "Kapitan uruchomi misję, gdy wszyscy będą gotowi.", 14, muted)
                }
                if (!statusText.isNullOrBlank()) {
                    spacer(this, 6)
                    label(this, statusText!!, 14, orange)
                }
            }
            spacer(body, 12)
            playerList(body)
            spacer(body, 14)
            if (hostMode) button(body, "START MISJI", orange) {
                engine?.start()
                acceptSnapshot(engine?.snapshot() ?: snapshot)
            }
            spacer(body, 10)
            button(body, "ROZŁĄCZ", panel) { disconnect(); showMenu() }
        }
    }

    private fun showGame() {
        currentPage = "game"
        render { body ->
            topBar(body, "MISJA • FALA ${snapshot.round}")
            panel(body) {
                label(this, "KADŁUB   ${snapshot.hull}%", 16, if (snapshot.hull < 35) orange else Color.WHITE, true)
                spacer(this, 7)
                val hullTrack = LinearLayout(this@MainActivity).apply {
                    background = rounded(Color.rgb(38, 51, 74), Color.TRANSPARENT, 0)
                    addView(View(this@MainActivity).apply {
                        background = rounded(if (snapshot.hull < 35) orange else blue, Color.TRANSPARENT, 0)
                    }, LinearLayout.LayoutParams(0, dp(9), snapshot.hull.toFloat()))
                }
                addView(hullTrack, matchWrap())
                spacer(this, 8)
                label(this, "★ ${snapshot.score}     ⏱ ${snapshot.secondsLeft} s     👥 ${snapshot.players.size}", 14, muted, true)
            }
            spacer(body, 9)
            panel(body) {
                label(this, "◉  ${snapshot.event.ifBlank { "SIEĆ STATEKU STABILNA" }}", 15, orange, true)
                spacer(this, 5)
                label(this, snapshot.message, 14, muted)
            }
            spacer(body, 9)
            playerList(body)
            spacer(body, 9)
            val myTasks = snapshot.tasks.filter { it.playerId == localPlayerId }
            if (snapshot.phase == "ended") {
                panel(body) {
                    label(this, "KONIEC MISJI", 23, orange, true)
                    spacer(this, 6)
                    label(this, "Wynik końcowy: ${snapshot.score}", 17, Color.WHITE, true)
                }
                spacer(body, 12)
                if (hostMode) button(body, "NOWA MISJA", blue) {
                    engine?.start()
                    acceptSnapshot(engine?.snapshot() ?: snapshot)
                }
            } else if (myTasks.isEmpty()) {
                panel(body) {
                    label(this, "BRAK AWARII NA TWOJEJ KONSOLI", 15, blue, true)
                    spacer(this, 5)
                    label(this, "Czuwaj — kolejna usterka może nadejść w każdej chwili.", 13, muted)
                }
            } else {
                myTasks.forEach { task ->
                    panel(body) {
                        label(this, task.system, 13, orange, true)
                        spacer(this, 5)
                        label(this, task.instruction, 19, Color.WHITE, true)
                        spacer(this, 12)
                        task.choices.forEach { choice ->
                            button(this, choice, blue) {
                                val packet = JSONObject().put("type", "action").put("taskId", task.id).put("choice", choice)
                                if (hostMode) engine?.submit(localPlayerId, task.id, choice) else client?.send(packet)
                                if (hostMode) acceptSnapshot(engine?.snapshot() ?: snapshot)
                                pulse(this)
                            }
                            spacer(this, 7)
                        }
                    }
                    spacer(body, 9)
                }
            }
            spacer(body, 8)
            button(body, "OPUŚĆ MISJĘ", panel) { disconnect(); showMenu() }
        }
    }

    private fun playerList(target: LinearLayout) {
        panel(target) {
            label(this, "ZAŁOGA   ${snapshot.players.size}", 12, muted, true)
            spacer(this, 8)
            if (snapshot.players.isEmpty()) label(this, "Łączenie z załogą…", 14, muted)
            snapshot.players.forEach { player ->
                label(this, "●  ${player.name}${if (player.host) "  •  KAPITAN" else ""}", 15,
                    if (player.id == localPlayerId) blue else Color.WHITE, player.id == localPlayerId)
                spacer(this, 5)
            }
        }
    }

    private fun startRefreshLoop() {
        if (gameRefresh != null) return
        gameRefresh = object : Runnable {
            override fun run() {
                if (currentPage != "game") {
                    gameRefresh = null
                    return
                }
                if (hostMode) {
                    snapshot = engine?.tick() ?: snapshot
                }
                showGame()
                handler.postDelayed(this, 500)
            }
        }.also { handler.post(it) }
    }

    private fun stopRefreshLoop() {
        gameRefresh?.let(handler::removeCallbacks)
        gameRefresh = null
    }

    private fun disconnect() {
        stopRefreshLoop()
        hostRoom?.close()
        hostRoom = null
        client?.close()
        client = null
        engine = null
    }

    private fun render(content: (LinearLayout) -> Unit) {
        indicatorAnimator?.cancel()
        indicatorAnimator = null
        val scroll = ScrollView(this).apply {
            setBackgroundColor(navy)
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            scroll.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
                view.setPadding(0, bars.top, 0, bars.bottom)
                insets
            }
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), dp(12), dp(22), dp(24))
        }
        scroll.addView(body, FrameLayout.LayoutParams(-1, -2))
        setContentView(scroll)
        content(body)
    }

    private fun topBar(target: LinearLayout, title: String) {
        spacer(target, 10)
        centered(target, "SPACE PANIC", 13, blue, bold = true)
        spacer(target, 10)
        centered(target, title, 23, Color.WHITE, bold = true)
        spacer(target, 17)
    }

    private fun panel(target: LinearLayout, content: LinearLayout.() -> Unit) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(17), dp(15), dp(17), dp(15))
            background = rounded(panel, Color.rgb(34, 55, 87), 1)
        }
        content(box)
        target.addView(box, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(2) })
    }

    private fun button(target: LinearLayout, text: String, color: Int, action: () -> Unit): Button {
        val control = Button(this).apply {
            this.text = text
            setTextColor(if (color == panel || color == Color.rgb(32, 49, 78)) Color.WHITE else navy)
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            isAllCaps = false
            minHeight = dp(52)
            setPadding(dp(14), dp(9), dp(14), dp(9))
            background = rounded(color, Color.TRANSPARENT, 0)
            stateListAnimator = null
            setOnClickListener {
                animate().scaleX(0.97f).scaleY(0.97f).setDuration(80).withEndAction {
                    animate().scaleX(1f).scaleY(1f).setDuration(130).setInterpolator(AccelerateDecelerateInterpolator()).start()
                }.start()
                action()
            }
        }
        target.addView(control, matchWrap())
        return control
    }

    private fun label(target: LinearLayout, text: String, size: Int, color: Int, bold: Boolean = false) {
        target.addView(TextView(this).apply {
            this.text = text
            textSize = size.toFloat()
            setTextColor(color)
            gravity = Gravity.CENTER_VERTICAL
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }, matchWrap())
    }

    private fun centered(target: LinearLayout, text: String, size: Int, color: Int, bold: Boolean = false) {
        label(target, text, size, color, bold)
        (target.getChildAt(target.childCount - 1) as TextView).gravity = Gravity.CENTER
    }

    private fun spacer(target: LinearLayout, heightDp: Int) {
        target.addView(View(this), LinearLayout.LayoutParams(1, dp(heightDp)))
    }

    private fun rounded(fill: Int, stroke: Int, strokeDp: Int) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(15).toFloat()
        if (strokeDp > 0) setStroke(dp(strokeDp), stroke)
    }

    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun pulse(view: View) {
        view.animate().alpha(0.72f).setDuration(90).withEndAction {
            view.animate().alpha(1f).setDuration(150).start()
        }.start()
    }
}
