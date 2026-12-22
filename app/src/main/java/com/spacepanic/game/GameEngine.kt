package com.spacepanic.game

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.random.Random

data class CrewMember(val id: String, val name: String, val host: Boolean)

data class ShipTask(
    val id: String,
    val system: String,
    val instruction: String,
    val choices: List<String>,
    val correct: String,
    val playerId: String,
    val expiresAt: Long
)

private data class TaskTemplate(
    val system: String,
    val instruction: String,
    val choices: List<String>,
    val correct: String
)

data class GameSnapshot(
    val phase: String,
    val players: List<CrewMember>,
    val tasks: List<ShipTask>,
    val hull: Int,
    val score: Int,
    val round: Int,
    val secondsLeft: Int,
    val event: String,
    val message: String
) {
    fun forPlayer(playerId: String) = copy(tasks = tasks.filter { it.playerId == playerId })

    fun toJson(): JSONObject {
        val playersJson = JSONArray()
        players.forEach { playersJson.put(JSONObject().put("id", it.id).put("name", it.name).put("host", it.host)) }
        val tasksJson = JSONArray()
        tasks.forEach { task ->
            tasksJson.put(JSONObject()
                .put("id", task.id).put("system", task.system).put("instruction", task.instruction)
                .put("choices", JSONArray(task.choices)).put("correct", task.correct)
                .put("playerId", task.playerId).put("expiresAt", task.expiresAt))
        }
        return JSONObject().put("phase", phase).put("players", playersJson).put("tasks", tasksJson)
            .put("hull", hull).put("score", score).put("round", round)
            .put("secondsLeft", secondsLeft).put("event", event).put("message", message)
    }

    companion object {
        fun fromJson(json: JSONObject): GameSnapshot {
            val players = buildList {
                val array = json.optJSONArray("players") ?: JSONArray()
                for (i in 0 until array.length()) {
                    val player = array.getJSONObject(i)
                    add(CrewMember(player.getString("id"), player.getString("name"), player.optBoolean("host")))
                }
            }
            val tasks = buildList {
                val array = json.optJSONArray("tasks") ?: JSONArray()
                for (i in 0 until array.length()) {
                    val task = array.getJSONObject(i)
                    val choices = task.optJSONArray("choices") ?: JSONArray()
                    add(ShipTask(
                        task.getString("id"), task.getString("system"), task.getString("instruction"),
                        (0 until choices.length()).map { choices.getString(it) }, task.getString("correct"),
                        task.getString("playerId"), task.getLong("expiresAt")
                    ))
                }
            }
            return GameSnapshot(
                json.optString("phase", "lobby"), players, tasks, json.optInt("hull", 100),
                json.optInt("score"), json.optInt("round", 1), json.optInt("secondsLeft"),
                json.optString("event"), json.optString("message")
            )
        }
    }
}

/** Host-authoritative rules: clients only submit button choices, never state changes. */
class GameEngine(private val hostName: String) {
    private val crew = linkedMapOf("captain" to CrewMember("captain", hostName, true))
    private val activeTasks = linkedMapOf<String, ShipTask>()
    private var phase = "lobby"
    private var hull = 100
    private var score = 0
    private var round = 1
    private var roundEndsAt = 0L
    private var event = ""
    private var message = "Czekamy na załogę…"
    private var lastEventAt = 0L
    private var alienUntil = 0L
    private var oxygenFailure = false

    @Synchronized fun addPlayer(id: String, name: String) {
        crew[id] = CrewMember(id, name.take(18).ifBlank { "Załogant" }, false)
        if (phase == "playing") createTask(crew.getValue(id))
        message = "${crew.getValue(id).name} dołącza do załogi."
    }

    @Synchronized fun removePlayer(id: String) {
        val player = crew.remove(id) ?: return
        activeTasks.entries.removeAll { it.value.playerId == id }
        message = "${player.name} utracono połączenie."
    }

    @Synchronized fun start() {
        if (crew.isEmpty()) return
        phase = "playing"
        hull = 100
        score = 0
        round = 1
        oxygenFailure = false
        alienUntil = 0L
        event = "NAPĘD GOTOWY"
        message = "Alarm! Wykonuj instrukcje swojej konsoli."
        activeTasks.clear()
        crew.values.forEach(::createTask)
        roundEndsAt = System.currentTimeMillis() + ROUND_LENGTH
        lastEventAt = System.currentTimeMillis()
    }

    @Synchronized fun submit(playerId: String, taskId: String, choice: String) {
        val task = activeTasks.values.firstOrNull { it.id == taskId } ?: return
        if (phase != "playing" || task.playerId != playerId || task.expiresAt <= System.currentTimeMillis()) return
        activeTasks.remove(playerId)
        if (choice == task.correct) {
            score += 100 * round
            message = "Dobra robota! ${task.system} działa."
        } else {
            hull = (hull - 9).coerceAtLeast(0)
            message = "BŁĄD! ${task.system} uległ uszkodzeniu."
        }
        crew[playerId]?.let(::createTask)
        if (hull <= 0) finish()
    }

    @Synchronized fun tick(now: Long = System.currentTimeMillis()): GameSnapshot {
        if (phase == "playing") {
            val expired = activeTasks.values.filter { it.expiresAt <= now }
            expired.forEach { task ->
                activeTasks.remove(task.playerId)
                hull = (hull - (8 + round)).coerceAtLeast(0)
                message = "Za późno! Awaria: ${task.system}."
                crew.values.firstOrNull { it.id == task.playerId }?.let(::createTask)
            }
            if (now >= roundEndsAt && phase == "playing") {
                round++
                roundEndsAt = now + (ROUND_LENGTH - (round * 1_000L)).coerceAtLeast(12_000L)
                message = "FALA $round — awarie przyspieszają!"
                crew.values.filter { player -> activeTasks.values.none { it.playerId == player.id } }
                    .forEach(::createTask)
            }
            if (now - lastEventAt >= EVENT_INTERVAL) {
                triggerEvent(now)
                lastEventAt = now
            }
            if (now >= alienUntil && event == "OBCE ŻYCIE W POBLIŻU") {
                event = "SEKTOR CZYSTY"
                if (phase == "playing") message = "Obcy odlecieli. Uff."
            }
            if (hull <= 0) finish()
        }
        return GameSnapshot(
            phase, crew.values.toList(), activeTasks.values.toList(), hull, score, round,
            if (phase == "playing") ((roundEndsAt - now) / 1_000L).coerceAtLeast(0).toInt() else 0,
            event, message
        )
    }

    @Synchronized fun snapshot() = tick()

    private fun createTask(player: CrewMember) {
        val templates = listOf(
            TaskTemplate("REAKTOR", "Stabilizuj rdzeń: wybierz {x}", listOf("Zwiększ moc", "Zmniejsz moc", "Odprowadź ciepło"), "Odprowadź ciepło"),
            TaskTemplate("TLEN", "Uzupełnij zapasy: wybierz {x}", listOf("Otwórz zawór", "Zamknij zawór", "Przepłucz filtr"), "Przepłucz filtr"),
            TaskTemplate("OSŁONY", "Wzmocnij tarczę: wybierz {x}", listOf("Przekieruj energię", "Wyłącz osłony", "Zrestartuj radar"), "Przekieruj energię"),
            TaskTemplate("ŁĄCZNOŚĆ", "Przywróć sygnał: wybierz {x}", listOf("Zestroj antenę", "Zwiększ szum", "Odłącz radio"), "Zestroj antenę"),
            TaskTemplate("SILNIKI", "Napraw ciąg: wybierz {x}", listOf("Zwiększ ciąg", "Zresetuj pompę", "Zamknij śluzę"), "Zresetuj pompę")
        )
        val activeSystems = activeTasks.values.map { it.system }.toSet()
        val template = templates.filterNot { it.system in activeSystems }.ifEmpty { templates }.random()
        val task = ShipTask(
            UUID.randomUUID().toString(), template.system,
            template.instruction.replace("{x}", template.correct),
            template.choices, template.correct, player.id,
            System.currentTimeMillis() + (18_000L - round * 700L).coerceAtLeast(7_000L)
        )
        activeTasks[player.id] = task
    }

    private fun triggerEvent(now: Long) {
        when (Random.nextInt(4)) {
            0 -> {
                event = "OBCE ŻYCIE W POBLIŻU"
                alienUntil = now + 9_000L
                hull = (hull - (4 + round)).coerceAtLeast(0)
                message = "Obcy atakują! Naprawiaj systemy!"
            }
            1 -> {
                oxygenFailure = !oxygenFailure
                event = if (oxygenFailure) "WYCIEK TLENU" else "TLEN USTABILIZOWANY"
                if (oxygenFailure) hull = (hull - 3).coerceAtLeast(0)
                message = if (oxygenFailure) "Awaria tlenu — działaj szybko!" else "Rezerwa tlenu uzupełniona."
            }
            2 -> {
                event = "BURZA KOSMICZNA"
                hull = (hull - (3 + round)).coerceAtLeast(0)
                message = "Burza uszkadza kadłub!"
            }
            else -> {
                event = "ZAKŁÓCENIA ŁĄCZNOŚCI"
                message = "Sygnał słaby — trzymajcie się razem!"
            }
        }
    }

    private fun finish() {
        phase = "ended"
        activeTasks.clear()
        event = "UTRACONO STATEK"
        message = "Koniec misji — wynik: $score"
    }

    private companion object {
        const val ROUND_LENGTH = 35_000L
        const val EVENT_INTERVAL = 12_000L
    }
}
