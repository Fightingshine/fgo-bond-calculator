package com.fgo.bond.core.rules

import com.fgo.bond.core.model.*

object BondEventInspector {
    fun syncOptionForQuest(dataset: CompactBondDataset, quest: QuestPhaseData?, option: BondSolverOption): BondSolverOption {
        val campaigns = inspectEventPanel(dataset, quest, option).campaigns.groupBy { it.eventId }
            .mapValues { (_, items) -> items.associate { it.campaignIdx to it.enabled } }
        return option.copy(campaigns = campaigns)
    }

    fun inspectEventPanel(dataset: CompactBondDataset, quest: QuestPhaseData?, option: BondSolverOption): EventPanelState {
        if (quest == null || quest.isCustom) return EventPanelState(0, null, emptyList(), emptyList())
        val eventId = quest.logicEventId
        val skills = dataset.servants.values.asSequence().flatMap { BondReleaseRules.resolveBondEventSkills(it, quest) }
            .filter { it.bondEffects.isNotEmpty() }.map { it.skillId }.distinct().sorted().toList()
        val campaigns = eligibleCampaigns(dataset, quest).map { (event, campaign) ->
            EventCampaignToggleItem(event.id, event.nameCn, event.startedAt, event.endedAt, campaign.idx,
                campaign.calcType, campaign.value, isEnabled(option, quest, event, campaign))
        }.toList()
        return EventPanelState(eventId, dataset.events[eventId]?.nameCn, skills, campaigns)
    }

    fun campaignBonusesFor(dataset: CompactBondDataset, quest: QuestPhaseData, option: BondSolverOption, servantId: Int): List<Pair<Int, Int>> =
        eligibleCampaigns(dataset, quest).mapNotNull { (event, campaign) ->
            if (!isEnabled(option, quest, event, campaign) || (campaign.targetIds.isNotEmpty() && servantId !in campaign.targetIds)) {
                return@mapNotNull null
            }
            val rate = when (campaign.calcType) {
                CampaignCalcType.ADDITION -> campaign.value.coerceAtLeast(0)
                CampaignCalcType.MULTIPLICATION -> (campaign.value.toLong() - 1000).coerceAtLeast(0).toInt()
                else -> 0
            }
            if (rate > 0) event.id to rate else null
        }.toList()

    private fun isEnabled(option: BondSolverOption, quest: QuestPhaseData, event: EventData, campaign: CampaignData): Boolean =
        option.campaigns[event.id]?.get(campaign.idx) ?: (quest.closedAt < BondReleaseRules.kNeverClosedTimestamp)

    private fun eligibleCampaigns(dataset: CompactBondDataset, quest: QuestPhaseData): Sequence<Pair<EventData, CampaignData>> {
        if (quest.isCustom) return emptySequence()
        val groups = dataset.wars[quest.warId]?.groups.orEmpty().filter {
            it.questType == quest.type && it.questAfterClear == quest.afterClear
        }.map { it.id }.toSet()
        return dataset.events.values.asSequence().filter {
            it.startedAt < quest.closedAt && it.endedAt > quest.openedAt && it.isCampaignQuest(quest.id)
        }.sortedByDescending { it.startedAt }.flatMap { event ->
            event.campaigns.asSequence().filter { campaign ->
                campaign.target == "questFriendship" && (campaign.warIds.isEmpty() || quest.warId in campaign.warIds) &&
                    (campaign.warGroupIds.isEmpty() || campaign.warGroupIds.any { it in groups })
            }.map { event to it }
        }
    }
}
