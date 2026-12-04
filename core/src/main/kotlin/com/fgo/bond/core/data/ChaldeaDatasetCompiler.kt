package com.fgo.bond.core.data

import com.fgo.bond.core.model.*
import com.fgo.bond.core.rules.BondEffectExtractor
import com.fgo.bond.core.rules.BondReleaseRules
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

class ChaldeaDatasetCompiler {
    suspend fun compile(version: DataVersion, rawFiles: Map<String, File>): CompactBondDataset {
        val context = currentCoroutineContext()
        val checkActive = { context.ensureActive() }
        val files = version.files.values.groupBy(FileVersion::key)
        fun visit(key: String, projection: JsonProjection, accept: (JsonObject) -> Unit) {
            for (manifest in files[key].orEmpty()) {
                readShard(rawFiles.getValue(manifest.filename), checkActive) { reader ->
                    readRecords(reader, projection) { row -> checkActive(); accept(row) }
                }
            }
        }
        val mappings = JsonObject()
        for (key in listOf("mappingData", "mappingPatch")) {
            for (entry in files[key].orEmpty()) {
                readShard(rawFiles.getValue(entry.filename), checkActive) { reader ->
                    reader.beginObject()
                    // The named shard can be ignored only insofar as all of its fields are prose.
                    while (reader.hasNext()) {
                        val name = reader.nextName()
                        if (name in mappingFields) {
                            val value = JsonProjection.all.read(reader)
                            val old = mappings[name]
                            if (old is JsonObject && value is JsonObject) mergeDeep(old, value) else mappings.add(name, value)
                        } else reader.skipValue()
                    }
                    reader.endObject()
                }
            }
        }
        val constData = files["constData"]?.lastOrNull()?.let {
            readShard(rawFiles.getValue(it.filename), checkActive, constFields::read).obj()
        }.obj()
        val maxRate = constData["constants"].obj().let { it.num("MAX_FRIEND_SHIP_UP_RATIO", it.num("maxFriendShipUpRatio", 5000)) }
        val levels = constData["userLevel"].obj().entrySet().mapNotNull { (key, value) ->
            val lv = key.toIntOrNull() ?: return@mapNotNull null
            val cost = value.int() ?: value.obj()["maxCost"].int() ?: return@mapNotNull null
            lv to cost
        }.toMap()

        val dates = mutableMapOf<Int, Long>()
        visit("wiki.servants", JsonProjection.fields("collectionNo", "releasedAt")) { dates[it.num("collectionNo")] = it.long("releasedAt") }
        val entities = mutableMapOf<Int, EntityBrief>()
        val entityTypes = mutableMapOf<Int, String>()
        visit("entities", entityFields) {
            val id = it.num("id")
            entities[id] = EntityBrief(translate(mappings, "entity_names", it.str("name")), it["face"].text() ?: face(it))
            entityTypes[id] = it.str("type")
        }

        val baseFunctions = mutableMapOf<Int, JsonObject>()
        visit("baseFunctions", functionFields) { row ->
            val id = row.num("funcId")
            baseFunctions[id] = if (row.str("funcType") == BOND_FUNCTION) row else JsonObject().apply {
                add("funcType", row["funcType"])
            }
        }
        val baseSkills = mutableMapOf<Int, JsonObject>()
        visit("baseSkills", skillFields) { row ->
            val retained = row["functions"].rows().mapNotNull { function ->
                qualifyFunction(function.obj(), baseFunctions).takeIf { it.str("funcType") == BOND_FUNCTION }
            }
            if (row.hasValue("functions")) row.add("functions", com.google.gson.JsonArray().apply { retained.forEach(::add) })
            baseSkills[row.num("id")] = row
        }

        val servants = mutableMapOf<Int, ServantData>()
        visit("servants", servantFields) { row ->
            val servant = servant(row, dates, mappings, baseSkills, baseFunctions, entityTypes[row.num("id")].orEmpty())
            servants[servant.id] = servant
        }
        val ces = mutableMapOf<Int, CraftEssenceData>()
        visit("craftEssences", ceFields) { row ->
            val id = row.num("id")
            val skills = row["skills"].rows().map { resolveSkill(it.obj(), baseSkills, baseFunctions) }
            val name = row.str("name")
            ces[id] = CraftEssenceData(id, row.num("collectionNo"), name, translate(mappings, "ce_names", name),
                row.num("rarity"), row.num("cost"), row.num("lvMax"), face(row), row.hasValue("region") || row.bool("isRegionSpecific"),
                skills.any { skill -> skill.functions.any { it["functvals"].ids().isNotEmpty() || overwrite(it).isNotEmpty() } },
                BondEffectExtractor.activatedSkills(skills, false) { it.reference }.flatMap { effects(it, id) },
                BondEffectExtractor.activatedSkills(skills, true) { it.reference }.flatMap { effects(it, id) })
        }

        val events = mutableMapOf<Int, EventData>()
        for (key in listOf("campaigns", "events")) visit(key, eventFields) { row ->
            val id = row.num("id")
            if (id !in removedEvents) events[id] = event(row, mappings, events[id])
        }
        val groups = linkedMapOf<Int, MutableSet<Int>>()
        visit("questGroups", JsonProjection.fields("questId", "type", "groupId", "eventId", "questIds")) { row ->
            if (row.str("type") in setOf("1", "eventQuest")) {
                groups.getOrPut(row.num("groupId", row.num("eventId"))) { linkedSetOf() }
                    .addAll(if (row.hasValue("questIds")) row["questIds"].ids() else listOf(row.num("questId")))
            }
        }
        val firstGroupByQuest = mutableMapOf<Int, Int>()
        for ((id, quests) in groups) if (id != 0) quests.forEach { firstGroupByQuest.putIfAbsent(it, id) }
        fun logicEvent(questId: Int, war: WarData?): Int = realWarEvent(war, events) ?: firstGroupByQuest[questId] ?: 0

        val wars = mutableMapOf<Int, WarData>()
        val metadata = mutableMapOf<Int, QuestMetadata>()
        visit("wars", warFields) { row ->
            val id = row.num("id")
            val name = row.str("name")
            val war = WarData(id, name, row.str("longName"), row.num("eventId"), row["flags"].rows().mapNotNull { it.text() },
                row["groups"].rows().map { it.obj().let { group -> WarGroupRule(group.num("id"), group.str("questType", "main"), group.str("questAfterClear", "close")) } },
                translate(mappings, "war_names", name, translate(mappings, "event_names", name)))
            wars[id] = war
            for (spot in row["spots"].rows()) for (quest in spot.obj()["quests"].rows()) {
                checkActive()
                val data = quest.obj()
                val questId = data.num("id")
                metadata[questId] = metadata(data, war, mappings, logicEvent(questId, war))
            }
        }
        val summaries = mutableMapOf<Long, QuestPhaseSummary>()
        visit("questPhaseDetails", JsonProjection.fields("questId", "id", "phase", "bond")) { row ->
            val id = row.num("questId", row.num("id"))
            val phase = row.num("phase")
            summaries[questPhaseKey(id, phase)] = QuestPhaseSummary(id, phase, row.num("bond"))
        }
        val phases = mutableMapOf<Long, QuestPhaseData>()
        visit("questPhases", questFields) { row ->
            val id = row.num("id")
            val war = wars[row.num("warId", metadata[id]?.warId ?: 0)]
            val phase = phase(row, metadata[id] ?: metadata(row, war, mappings, logicEvent(id, war)))
            phases[questPhaseKey(id, phase.phase)] = phase
            metadata.putIfAbsent(id, metadata(row, war, mappings, logicEvent(id, war)))
        }
        checkActive()
        return CompactBondDataset(version, servants, ces, entities, wars, metadata, phases, summaries, events,
            groups.map { EventQuestGroup(it.key, it.value) }, regions(mappings["entity_release"]), regions(mappings["costume_release"]),
            mappings["svt_trait_release"].obj().entrySet().mapNotNull { (key, value) -> key.toIntOrNull()?.let { it to regions(value) } }.toMap(),
            maxRate, levels, constData["cnReplace"].obj().entrySet().mapNotNull { (key, value) -> value.text()?.let { key to it } }.toMap(),
            constData["subEvents"].obj().entrySet().mapNotNull { (key, value) -> key.toIntOrNull()?.let { it to value.ids() } }.toMap(), dates, names(mappings, "trait"), names(mappings, "event_trait"), CURRENT_DATASET_COMPILER_VERSION)
    }

    private fun servant(row: JsonObject, dates: Map<Int, Long>, mappings: JsonObject,
                        baseSkills: Map<Int, JsonObject>, baseFunctions: Map<Int, JsonObject>, entityType: String): ServantData {
        val id = row.num("id")
        val collection = row.num("collectionNo")
        // Chaldea minified JSON omits default SvtType.normal; treat blank type as "normal".
        val type = row.str("type").ifBlank { entityType }.ifBlank { "normal" }
        val name = row.str("name")
        val baseTraits = (row["traits"] ?: row["individuality"]).ids()
        val ascension = row["ascensionAdd"].obj()
        val traits = (ascension["individuality2"] ?: ascension["individuality"]).obj()
        val attributes = ascension["attribute"].obj()
        val costs = ascension["overwriteCost"].obj()
        fun resolveTraits(raw: JsonElement, attribute: JsonElement?): List<Int> {
            val original = raw.ids()
            val replacement = attributeTraits[attribute.text()] ?: return original
            val withFallback = original.ifEmpty { baseTraits }
            return if (replacement in withFallback) original else withFallback.filter { it !in 200..209 } + replacement
        }
        val costumes = mutableMapOf<Int, CostumeData>()
        val costumeTraits = traits["costume"].obj().entrySet().mapNotNull { (key, value) ->
            key.toIntOrNull()?.let { it to resolveTraits(value, attributes["costume"].obj()[key]) }
        }.toMap()
        val costumeCosts = costs["costume"].obj().entrySet().mapNotNull { (key, value) ->
            key.toIntOrNull()?.let { limit -> value.int()?.let { limit to it } }
        }.toMap()
        val profile = row["profile"].obj()["costume"] ?: row["costumes"]
        for ((rawKey, value) in profile.obj().entrySet()) {
            val costume = value.obj()
            val key = rawKey.toIntOrNull() ?: continue
            val costumeId = costume.num("id", key)
            val battleId = costume.num("battleCharaId", key)
            val costumeName = costume.str("name", costume.str("nameCn"))
            costumes[key] = CostumeData(costumeId, battleId, costume.num("costumeCollectionNo", costume.num("collectionNo")),
                translate(mappings, "costume_names", costumeName), costumeCosts[key] ?: costume["overwriteCost"].int(),
                costumeTraits[key] ?: costume["individuality"].ids())
        }
        val passive = row["extraPassive"].rows().flatMap { element ->
            val entry = element.obj()
            val skillId = entry.num("id", entry.num("skillId"))
            if (skillId == 970663) return@flatMap emptyList()
            val resolved = resolveSkill(entry, baseSkills, baseFunctions)
            val bond = effects(resolved, 0)
            resolved.row["extraPassive"].rows().ifEmpty { listOf(entry).filter { it.hasValue("num") } }.map { raw ->
                val record = raw.obj()
                ExtraPassiveRecord(skillId, record.num("num"), record.num("priority"), record.long("startedAt"),
                    record.long("endedAt", Long.MAX_VALUE), setOf(record.num("eventId"), record["script"].obj().num("otherValidEventId")) - 0, bond)
            }
        }
        return ServantData(id, collection, name, translate(mappings, "svt_names", name), row.num("classId"),
            (collection > 0 && type in setOf("normal", "heroine")) || id in transformIds,
            row.num("rarity"), row.num("cost"), face(row), baseTraits,
            traits["ascension"].obj().entrySet().mapNotNull { (key, value) -> key.toIntOrNull()?.let { it to resolveTraits(value, attributes["ascension"].obj()[key]) } }.toMap(),
            costs["ascension"].obj().entrySet().mapNotNull { (key, value) -> key.toIntOrNull()?.let { limit -> value.int()?.let { limit to it } } }.toMap(),
            row["traitAdd"].rows().map { it.obj().let { item -> TraitAddData(item.num("eventId"), item.num("limitCount", -1), (item["trait"] ?: item["traits"]).ids()) } },
            costumes, passive, BondReleaseRules.releasedAt(collection, dates),
            row["script"].obj()["transformInfo"].obj()["saveTransform"].int()?.takeIf { it != 0 }, costumeTraits, costumeCosts)
    }

    private data class ResolvedSkill(val row: JsonObject, val reference: SkillSvtRef, val functions: List<JsonObject>)

    private fun resolveSkill(inline: JsonObject, skills: Map<Int, JsonObject>, functions: Map<Int, JsonObject>): ResolvedSkill {
        val row = if (inline.hasValue("type")) inline else overlay(inline, skills[inline.num("id")])
        fun reference(json: JsonObject) = SkillSvtRef(json.num("svtId"), json.num("num"), json.num("priority"), json.num("condLimitCount"), json.num("strengthStatus"))
        val local = reference(row)
        val ref = row["skillSvts"].rows().map { reference(it.obj()) }.firstOrNull {
            it.svtId == local.svtId && it.num == local.num && it.priority == local.priority
        } ?: local
        return ResolvedSkill(row, ref, row["functions"].rows().map { qualifyFunction(it.obj(), functions) }.filter { it.str("funcType") == BOND_FUNCTION })
    }

    private fun qualifyFunction(row: JsonObject, base: Map<Int, JsonObject>): JsonObject =
        if (row.hasValue("funcType")) row else overlay(row, base[row.num("funcId")])

    private fun overlay(row: JsonObject, base: JsonObject?): JsonObject {
        if (base == null) return row
        return JsonObject().apply {
            row.entrySet().forEach { (key, value) -> add(key, value) }
            base.entrySet().forEach { (key, value) -> add(key, value) }
        }
    }

    private fun effects(skill: ResolvedSkill, ceId: Int): List<BondEffectData> = skill.functions.mapNotNull { row ->
        val scope = when (row.str("funcTargetType")) {
            "self" -> if (ceId == 9401060) BondEffectScope.TEAM else BondEffectScope.SELF
            "ptFull" -> BondEffectScope.TEAM
            else -> return@mapNotNull null
        }
        val values = row["svals"].rows().firstOrNull()?.obj()
        val follower = row["followerVals"].rows().firstOrNull()?.obj()?.let(::effectValues)
        if (values == null && follower == null) return@mapNotNull null
        val normal = values?.let(::effectValues) ?: BondEffectValues()
        val overwrite = overwrite(row)
        BondEffectData(scope, normal.rate, normal.value, skill.row["actIndividuality"].ids(), normal.individuality, overwrite,
            if (overwrite.isEmpty()) row["functvals"].ids() else emptyList(), row["funcquestTvals"].ids(), normal.eventId, follower, normal.applySupportSvt)
    }

    private fun effectValues(values: JsonObject) = BondEffectValues(values.num("RateCount"), values.num("AddCount"),
        values.num("Individuality"), values.num("EventId"), values["ApplySupportSvt"].int())

    private fun overwrite(row: JsonObject): List<List<Int>> = BondEffectExtractor.getOverwriteTvalsList(
        row["overWriteTvalsList"].rows().map { it.ids() }, row["script"].obj()["overwriteTvals"].rows().map { it.ids() })

    private fun event(row: JsonObject, mappings: JsonObject, previous: EventData?): EventData {
        val name = row.str("name", previous?.name.orEmpty())
        val campaigns = row["campaigns"].rows().mapNotNull { element ->
            val rule = element.obj()
            if (rule.str("target") != "questFriendship") return@mapNotNull null
            val type = when (rule.str("calcType")) {
                "addition" -> CampaignCalcType.ADDITION
                "multiplication" -> CampaignCalcType.MULTIPLICATION
                "fixedValue" -> CampaignCalcType.FIXED_VALUE
                else -> CampaignCalcType.NONE
            }
            CampaignData(rule.num("idx"), type, rule.num("value"), rule["targetIds"].ids().toSet(), rule["warIds"].ids().toSet(), rule["warGroupIds"].ids().toSet())
        }
        val campaignQuests = row["campaignQuests"].rows().map {
            it.obj().let { rule -> CampaignQuestRule(rule.num("questId"), rule.num("phase"), rule.bool("isExcepted")) }
        }
        return EventData(row.num("id"), name, row.str("shortName", previous?.shortName.orEmpty()), row.long("startedAt", previous?.startedAt ?: 0),
            row.long("endedAt", previous?.endedAt ?: 0), if (row.hasValue("campaignQuests")) campaignQuests else previous?.campaignQuests.orEmpty(),
            (previous?.campaigns.orEmpty() + campaigns).associateBy { it.idx }.values.toList(), translate(mappings, "event_names", name))
    }

    private fun mergeDeep(target: JsonObject, patch: JsonObject) {
        for ((name, value) in patch.entrySet()) {
            val old = target[name]
            if (old is JsonObject && value is JsonObject) mergeDeep(old, value) else target.add(name, value)
        }
    }

    private fun names(mapping: JsonObject, key: String): Map<Int, String> = mapping[key].obj().entrySet().mapNotNull { (id, value) ->
        val name = value.obj()["CN"].text() ?: value.text() ?: return@mapNotNull null
        id.toIntOrNull()?.let { it to name }
    }.toMap()

    private fun regions(element: JsonElement?): Map<Region, Set<Int>> = Region.entries.mapNotNull { region ->
        val value = element.obj()[region.name] ?: return@mapNotNull null
        if (value.isJsonNull) null else region to value.ids().toSet()
    }.toMap()

    private fun face(row: JsonObject): String? {
        val faces = row["extraAssets"].obj()["faces"].obj()
        val ascension = faces["ascension"].obj()
        return row["faceUrl"].text() ?: ascension["1"].text() ?: ascension.entrySet().firstOrNull()?.value.text()
            ?: faces["equip"].obj().entrySet().firstOrNull()?.value.text()
    }

    companion object {
        private const val BOND_FUNCTION = "servantFriendshipUp"
        private val removedEvents = setOf(71543, 71558)
        private val transformIds = setOf(600710, 2501500, 1002100, 505700)
        private val attributeTraits = mapOf("human" to 202, "sky" to 200, "earth" to 201, "star" to 203, "beast" to 204)
        private val mappingFields = setOf("svt_names", "ce_names", "entity_names", "event_names", "war_names", "quest_names", "costume_names", "skill_names", "trait", "event_trait", "entity_release", "costume_release", "svt_trait_release")
        private val effectValues = JsonProjection.first(JsonProjection.fields("RateCount", "AddCount", "Individuality", "EventId", "ApplySupportSvt"))
        private val functionFields = JsonProjection.fields("funcId", "funcType", "funcTargetType", "functvals", "funcquestTvals", "overWriteTvalsList", nested = mapOf(
            "script" to JsonProjection.fields("overwriteTvals"), "svals" to effectValues, "followerVals" to effectValues))
        private val skillRefs = JsonProjection.fields("svtId", "num", "priority", "condLimitCount", "strengthStatus")
        private val passiveFields = JsonProjection.fields("num", "priority", "eventId", "startedAt", "endedAt", nested = mapOf("script" to JsonProjection.fields("otherValidEventId")))
        private val skillFields = JsonProjection.fields("id", "skillId", "type", "name", "actIndividuality", "svtId", "num", "priority", "condLimitCount", "strengthStatus", "eventId", "startedAt", "endedAt", nested = mapOf(
            "script" to JsonProjection.fields("otherValidEventId"), "skillSvts" to skillRefs, "functions" to functionFields, "extraPassive" to passiveFields))
        private val extraAssets = JsonProjection.fields("faces")
        private val entityFields = JsonProjection.fields("id", "name", "type", "face", "faceUrl", nested = mapOf("extraAssets" to extraAssets))
        private val ceFields = JsonProjection.fields("id", "name", "collectionNo", "rarity", "cost", "lvMax", "faceUrl", "region", "isRegionSpecific", nested = mapOf("skills" to skillFields, "extraAssets" to extraAssets))
        private val costumeFields = JsonProjection.dictionary(JsonProjection.fields("id", "battleCharaId", "costumeCollectionNo", "collectionNo", "name", "nameCn", "overwriteCost", "individuality"))
        private val servantFields = JsonProjection.fields("id", "collectionNo", "name", "classId", "rarity", "cost", "type", "isUserSvt", "traits", "individuality", "faceUrl", nested = mapOf(
            "ascensionAdd" to JsonProjection.fields("attribute", "individuality", "individuality2", "overwriteCost"),
            "traitAdd" to JsonProjection.fields("eventId", "limitCount", "trait", "traits"), "extraPassive" to skillFields,
            "profile" to JsonProjection.fields(nested = mapOf("costume" to costumeFields)), "costumes" to costumeFields,
            "script" to JsonProjection.fields(nested = mapOf("transformInfo" to JsonProjection.fields("saveTransform"))), "extraAssets" to extraAssets))
        private val eventFields = JsonProjection.fields("id", "name", "shortName", "startedAt", "endedAt", nested = mapOf(
            "campaignQuests" to JsonProjection.fields("questId", "phase", "isExcepted"),
            "campaigns" to JsonProjection.fields("idx", "target", "calcType", "value", "targetIds", "warIds", "warGroupIds")))
        private val constFields = JsonProjection.fields("cnReplace", "subEvents", nested = mapOf(
            "userLevel" to JsonProjection.dictionary(JsonProjection.fields("maxCost")),
            "constants" to JsonProjection.fields("MAX_FRIEND_SHIP_UP_RATIO", "maxFriendShipUpRatio")))
        private val metadataFields = JsonProjection.fields(*metadataNames)
        private val warFields = JsonProjection.fields("id", "name", "longName", "eventId", "flags", nested = mapOf(
            "groups" to JsonProjection.fields("id", "questType", "questAfterClear"),
            "spots" to JsonProjection.fields(nested = mapOf("quests" to metadataFields))))
    }
}


