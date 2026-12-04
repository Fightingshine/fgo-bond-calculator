package com.fgo.bond.core.data

import com.fgo.bond.core.model.*
import com.google.gson.JsonObject

internal val metadataNames = arrayOf("id", "name", "nameCn", "warId", "chapterNameCn", "type", "afterClear",
    "phases", "phasesNoBattle", "openedAt", "closedAt", "logicEventId")

private val restrictionFields = JsonProjection.fields("type", "rangeType", "targetVals")
internal val questFields = JsonProjection.fields(*metadataNames, "phase", "bond", "individuality", "phaseIndividuality",
    "isUseGrandBoard", "grandBoardInitPos", nested = mapOf(
        "battleBg" to JsonProjection.fields("individuality"),
        "restrictions" to JsonProjection.fields("type", "rangeType", "targetVals", nested = mapOf("restriction" to restrictionFields)),
        "extraDetail" to JsonProjection.fields("isUseGrandBoard", "isUseGrandBoardInitPos")
    ))

internal fun translate(mappings: JsonObject, field: String, name: String, fallback: String = name): String {
    val value = mappings[field].obj()[name]
    return value.obj()["CN"].text() ?: value.text() ?: fallback
}

internal fun realWarEvent(war: WarData?, events: Map<Int, EventData>): Int? =
    war?.takeIf { !it.isMainStory && it.eventId != 0 && it.eventId in events }?.eventId

internal fun metadata(row: JsonObject, war: WarData?, mappings: JsonObject = JsonObject(), logicEventId: Int = 0): QuestMetadata {
    val name = row.str("name")
    return QuestMetadata(row.num("id"), row.str("nameCn", translate(mappings, "quest_names", name)),
        row.num("warId", war?.id ?: 0), row.str("chapterNameCn", war?.nameCn.orEmpty()), row.str("type"), row.str("afterClear"),
        row["phases"].ids(), row["phasesNoBattle"].ids(), row.long("openedAt"), row.long("closedAt"), row.num("logicEventId", logicEventId))
}

internal fun phase(row: JsonObject, metadata: QuestMetadata): QuestPhaseData {
    val extra = row["extraDetail"].obj()
    val traits = if (row.hasValue("phaseIndividuality")) {
        val phaseTraits = row["phaseIndividuality"].ids()
        (row["battleBg"].obj()["individuality"].ids() + phaseTraits.filter { it >= 0 }).toSet()
            .minus(phaseTraits.filter { it < 0 }.map { -it }.toSet()).toList()
    } else row["individuality"].ids()
    val restrictions = row["restrictions"].rows().map { entry ->
        val rule = (entry.obj()["restriction"] ?: entry).obj()
        val range = when (rule.str("rangeType")) {
            "equal", "EQUAL" -> RestrictionRangeType.EQUAL
            "notEqual", "NOT_EQUAL" -> RestrictionRangeType.NOT_EQUAL
            "above", "ABOVE" -> RestrictionRangeType.ABOVE
            "below", "BELOW" -> RestrictionRangeType.BELOW
            else -> RestrictionRangeType.OTHER
        }
        QuestRestrictionData(rule.str("type"), range, rule["targetVals"].ids())
    }
    return QuestPhaseData(metadata.id, row.num("phase"), metadata.nameCn, metadata.chapterNameCn, metadata.warId,
        row.str("type", metadata.type), row.str("afterClear", metadata.afterClear), row.num("bond"),
        row.long("openedAt", metadata.openedAt), row.long("closedAt", metadata.closedAt), traits, restrictions,
        if (row.hasValue("isUseGrandBoard")) row.bool("isUseGrandBoard") else extra.bool("isUseGrandBoard"),
        (row["grandBoardInitPos"] ?: extra["isUseGrandBoardInitPos"]).ids(), metadata.logicEventId,
        if (row.hasValue("phases")) row["phases"].ids() else metadata.phases,
        if (row.hasValue("phasesNoBattle")) row["phasesNoBattle"].ids() else metadata.phasesNoBattle)
}
