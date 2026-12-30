package com.familywardrobe.app

import android.content.Context
import androidx.room.Room
import com.familywardrobe.app.ai.AgentOrchestrator
import com.familywardrobe.app.ai.LlmClient
import com.familywardrobe.app.ai.OpenAiCompatibleClient
import com.familywardrobe.app.core.security.AndroidSecretStore
import com.familywardrobe.app.data.link.HttpLinkPreviewFetcher
import com.familywardrobe.app.data.local.AppDatabase
import com.familywardrobe.app.data.order.OrderEnrichmentService
import com.familywardrobe.app.data.order.OrderImportService
import com.familywardrobe.app.data.photo.PhotoStore
import com.familywardrobe.app.data.prefs.AppPreferences
import com.familywardrobe.app.data.repo.ConversationRepository
import com.familywardrobe.app.data.repo.DeletionRepository
import com.familywardrobe.app.data.repo.MemberRepository
import com.familywardrobe.app.data.repo.WardrobeRepository
import com.familywardrobe.app.data.repo.WeatherRepository
import com.familywardrobe.app.domain.insight.InsightEngine
import com.familywardrobe.app.domain.outfit.OutfitEngine
import com.familywardrobe.app.services.AppServices
import com.familywardrobe.app.skills.SkillRegistry
import com.familywardrobe.app.skills.ToolRuntime
import com.familywardrobe.app.skills.builtin.FamilySkill
import com.familywardrobe.app.skills.builtin.OutfitSkill
import com.familywardrobe.app.skills.builtin.OverviewSkill
import com.familywardrobe.app.skills.builtin.WardrobeSkill
import com.familywardrobe.app.skills.builtin.WearSkill

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase = Room.databaseBuilder(
        appContext,
        AppDatabase::class.java,
        "wardrobe.db"
    ).addMigrations(AppDatabase.MIGRATION_1_2).build()

    val preferences = AppPreferences(appContext)
    val photoStore = PhotoStore(appContext)
    val secretStore = AndroidSecretStore(appContext)

    val memberRepository = MemberRepository(
        memberDao = database.memberDao(),
        factDao = database.memberFactDao(),
        preferences = preferences
    )
    val wardrobeRepository = WardrobeRepository(database)
    val deletionRepository = DeletionRepository(database, preferences)
    val conversationRepository = ConversationRepository(database)
    val weatherRepository = WeatherRepository()

    private val outfitEngine = OutfitEngine()
    private val insightEngine = InsightEngine()

    val services = AppServices(
        members = memberRepository,
        wardrobe = wardrobeRepository,
        conversation = conversationRepository,
        weather = weatherRepository,
        photos = photoStore,
        prefs = preferences,
        secrets = secretStore,
        outfitEngine = outfitEngine,
        insightEngine = insightEngine
    )

    val skillRegistry = SkillRegistry(
        listOf(
            FamilySkill(),
            WardrobeSkill(),
            OutfitSkill(),
            WearSkill(),
            OverviewSkill()
        )
    )
    val toolRuntime = ToolRuntime(skillRegistry, services)
    val llmClient: LlmClient = OpenAiCompatibleClient()
    val linkPreviewFetcher = HttpLinkPreviewFetcher()
    val orderImportService = OrderImportService(wardrobeRepository, photoStore, linkPreviewFetcher)
    val orderEnrichmentService = OrderEnrichmentService(
        wardrobe = wardrobeRepository,
        photos = photoStore,
        orderImportService = orderImportService,
        llm = llmClient,
        secrets = secretStore,
        preferences = preferences
    )
    val agent = AgentOrchestrator(
        services = services,
        registry = skillRegistry,
        runtime = toolRuntime,
        llm = llmClient,
        linkFetcher = linkPreviewFetcher
    )
}
