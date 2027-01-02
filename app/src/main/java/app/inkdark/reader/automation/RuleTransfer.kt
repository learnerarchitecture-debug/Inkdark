package app.inkdark.reader.automation

import app.inkdark.reader.core.ruleFromJson
import app.inkdark.reader.core.ruleToJson
import org.json.JSONArray
import org.json.JSONObject

/**
 * Rule-only import/export: a small JSON file holding just the custom "When → Then" rules, so a
 * rule set can be shared or versioned without touching the rest of the library backup. Plain
 * JSON on SAF; nothing leaves the device unless the user picks a destination.
 */
object RuleTransfer {

    fun export(rules: List<AutomationRule>): String = JSONObject().apply {
        put("app", "InkDark")
        put("kind", "rules")
        put("version", 1)
        put("exportedAt", System.currentTimeMillis())
        put("rules", JSONArray().apply { rules.forEach { put(ruleToJson(it)) } })
    }.toString(2)

    /**
     * Parses a rules JSON file. Throws [IllegalArgumentException] with a plain-language message
     * on anything that isn't an InkDark rules export.
     */
    fun import(json: String): List<AutomationRule> {
        val root = runCatching { JSONObject(json) }
            .getOrElse { throw IllegalArgumentException("That file isn't valid JSON") }
        if (root.optString("app") != "InkDark") {
            throw IllegalArgumentException("This file was not exported by InkDark")
        }
        if (root.optString("kind") != "rules" && root.optJSONArray("rules") == null) {
            throw IllegalArgumentException("This InkDark file doesn't contain any rules")
        }
        val arr = root.optJSONArray("rules") ?: JSONArray()
        val rules = (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { ruleFromJson(it) } }
        if (rules.isEmpty()) throw IllegalArgumentException("The rules file is empty")
        return rules
    }

    /** Merges imported rules over the current list: same id replaces, otherwise appended. */
    fun merge(current: List<AutomationRule>, imported: List<AutomationRule>): List<AutomationRule> {
        val byId = LinkedHashMap<String, AutomationRule>()
        current.forEach { byId[it.id] = it }
        for (rule in imported) {
            if (rule.id.isBlank()) continue
            byId[rule.id] = rule
        }
        return byId.values.toList()
    }
}
