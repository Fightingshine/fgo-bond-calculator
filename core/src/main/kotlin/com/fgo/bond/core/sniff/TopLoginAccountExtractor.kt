package com.fgo.bond.core.sniff

import com.fgo.bond.core.model.*
import com.fgo.bond.core.rules.BondReleaseRules
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

object TopLoginAccountExtractor {
    fun extract(decoded: DecodedTopLogin, dataset: CompactBondDataset, options: TopLoginImportOptions = TopLoginImportOptions()): TopLoginPreview {
        val tables = decoded.tables
        val game = tables["userGame"]?.firstOrNull()
        val friendCode = game?.text("friendCode").orEmpty()
        val region = when {
            "globalUser" in tables -> Region.NA
            game?.text("rkchannel") == "1000" -> Region.TW
            friendCode.length >= 12 -> Region.CN
            game != null -> Region.JP
            else -> Region.CN
        }
        val grandIds = tables["userSvtGrand"].orEmpty().map { it.long("userSvtId") }.toSet()
        val collections = tables["userSvtCollection"].orEmpty().associateBy { it.number("svtId") }
        val instances = listOf("userSvt", "userSvtStorage").flatMap { table ->
            tables[table].orEmpty().filter { it.number("status") and WITHDRAWAL == 0 }.map { row ->
                instance(row, table == "userSvtStorage", grandIds)
            }
        }.groupBy { it.svtId }
        val missing = sortedSetOf<Int>()
        val servants = buildMap {
            for ((id, group) in instances) {
                val servant = dataset.servants[id]?.takeIf { it.collectionNo > 0 } ?: continue
                val sorted = group.sortedWith(instanceOrder)
                val selected = (if (options.allowDuplicated) sorted else sorted.take(1)).filter {
                    (if (it.inStorage) options.includeSvtStorage else options.includeSvt) && (!options.onlyLocked || it.isLock)
                }
                val collection = collections[id]
                if (collection == null) {
                    if (group.any { !it.inStorage } || selected.isNotEmpty()) missing.add(id)
                    continue
                }
                if (selected.isEmpty()) continue
                val transformedId = servant.saveTransformSvtId?.takeIf { it != id }
                val costumes = unlockedCostumes(servant, collection) +
                    unlockedCostumes(dataset.servants[transformedId], collections[transformedId])
                val maxRank = collection.number("friendshipExceedCount") + if (id == BondReleaseRules.kMashSvtId) 5 else 10
                put(id, OwnedServantState(id, collection.number("friendshipRank"), maxRank, costumes, selected))
            }
        }
        val ces = if (options.includeCraft) buildMap {
            for ((id, collection) in collections) {
                val ce = dataset.craftEssences[id] ?: continue
                val number = BondReleaseRules.collectionNo(id, ce.collectionNo, region)
                val owned = collection.number("status") == 2
                val copies = instances[id].orEmpty()
                val lv = copies.maxOfOrNull { it.lv } ?: if (owned) collection.number("maxLv") else 0
                val limit = copies.maxOfOrNull { it.limitCount } ?: if (owned) collection.number("maxLimitCount") else 0
                put(number, OwnedCeState(number, owned, lv, limit))
            }
        } else emptyMap()
        val profile = UserAccountProfile(friendCode, region, game?.number("lv") ?: 0, servants, ces)
        return TopLoginPreview(profile, game != null, "userSvt" in tables, "userSvtStorage" in tables,
            "userSvtCollection" in tables, missing)
    }

    private const val WITHDRAWAL = 4
    private const val LOCK = 1
    private val instanceOrder = compareByDescending<ServantInstancePreview> { it.lv }
        .thenByDescending { it.skillLv1 + it.skillLv2 + it.skillLv3 }.thenBy { it.createdAt }.thenByDescending { it.id }

    private fun instance(row: JsonObject, storage: Boolean, grandIds: Set<Long>): ServantInstancePreview {
        val id = row.long("id")
        val lock = row.text("isLock")?.let { it == "1" || it.equals("true", ignoreCase = true) }
            ?: (row.number("status") and LOCK != 0)
        return ServantInstancePreview(id, row.number("svtId"), row.number("lv"), row.number("skillLv1"),
            row.number("skillLv2"), row.number("skillLv3"), row.long("createdAt"), row.number("limitCount"), lock, storage, id in grandIds)
    }

    private fun unlockedCostumes(servant: ServantData?, collection: JsonObject?): Set<Int> {
        if (servant == null || collection == null) return emptySet()
        val ids = collection["costumeIds"].asArray().orEmpty().mapNotNull { (it as? JsonPrimitive)?.intOrNull }.toSet()
        return servant.costumes.values.filter { it.id in ids }.map { it.battleCharaId }.toSet()
    }
}
