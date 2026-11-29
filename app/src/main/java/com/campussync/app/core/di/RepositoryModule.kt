package com.campussync.app.core.di

import com.campussync.app.data.repository.FirebaseAuthRepository
import com.campussync.app.data.repository.FirestoreAccountRepository
import com.campussync.app.data.repository.FirestoreAlumniRepository
import com.campussync.app.data.repository.FirestoreBoardRepository
import com.campussync.app.data.repository.FirestoreCareerRepository
import com.campussync.app.data.repository.FirestoreCampusAlertRepository
import com.campussync.app.data.repository.FirestoreChatRepository
import com.campussync.app.data.repository.FirestoreCollegeRepository
import com.campussync.app.data.repository.FirestoreDoubtRepository
import com.campussync.app.data.repository.FirestoreEventRepository
import com.campussync.app.data.repository.FirestoreFeedRepository
import com.campussync.app.data.repository.FirestoreJobRepository
import com.campussync.app.data.repository.FirestoreKarmaRepository
import com.campussync.app.data.repository.FirestoreMarketRepository
import com.campussync.app.data.repository.FirestoreModerationRepository
import com.campussync.app.data.repository.FirestoreNoticeRepository
import com.campussync.app.data.repository.FirestorePartnerRepository
import com.campussync.app.data.repository.FirestoreResourceRepository
import com.campussync.app.data.repository.FirestoreSafetyRepository
import com.campussync.app.data.repository.FirestoreSettingsRepository
import com.campussync.app.data.repository.FirestoreSosRepository
import com.campussync.app.data.repository.FirestoreStoryRepository
import com.campussync.app.data.repository.FirestoreTutorRepository
import com.campussync.app.data.repository.FirestoreUserRepository
import com.campussync.app.domain.repository.AccountRepository
import com.campussync.app.domain.repository.AlumniRepository
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.BoardRepository
import com.campussync.app.domain.repository.CareerRepository
import com.campussync.app.domain.repository.CampusAlertRepository
import com.campussync.app.domain.repository.ChatRepository
import com.campussync.app.domain.repository.CollegeRepository
import com.campussync.app.domain.repository.DoubtRepository
import com.campussync.app.domain.repository.EventRepository
import com.campussync.app.domain.repository.FeedRepository
import com.campussync.app.domain.repository.JobRepository
import com.campussync.app.domain.repository.KarmaRepository
import com.campussync.app.domain.repository.MarketRepository
import com.campussync.app.domain.repository.ModerationRepository
import com.campussync.app.domain.repository.NoticeRepository
import com.campussync.app.domain.repository.PartnerRepository
import com.campussync.app.domain.repository.ResourceRepository
import com.campussync.app.domain.repository.SafetyRepository
import com.campussync.app.domain.repository.SettingsRepository
import com.campussync.app.domain.repository.SosRepository
import com.campussync.app.domain.repository.StoryRepository
import com.campussync.app.domain.repository.TutorRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    abstract fun bindAuthRepository(implementation: FirebaseAuthRepository): AuthRepository

    @Binds
    abstract fun bindCollegeRepository(
        implementation: FirestoreCollegeRepository
    ): CollegeRepository

    @Binds
    abstract fun bindUserRepository(implementation: FirestoreUserRepository): UserRepository

    @Binds
    abstract fun bindFeedRepository(implementation: FirestoreFeedRepository): FeedRepository

    @Binds
    abstract fun bindStoryRepository(implementation: FirestoreStoryRepository): StoryRepository

    @Binds
    abstract fun bindSafetyRepository(implementation: FirestoreSafetyRepository): SafetyRepository

    @Binds
    abstract fun bindChatRepository(implementation: FirestoreChatRepository): ChatRepository

    @Binds
    abstract fun bindBoardRepository(implementation: FirestoreBoardRepository): BoardRepository

    @Binds
    abstract fun bindEventRepository(implementation: FirestoreEventRepository): EventRepository

    @Binds
    abstract fun bindNoticeRepository(implementation: FirestoreNoticeRepository): NoticeRepository

    @Binds
    abstract fun bindResourceRepository(
        implementation: FirestoreResourceRepository
    ): ResourceRepository

    @Binds
    abstract fun bindDoubtRepository(
        implementation: FirestoreDoubtRepository
    ): DoubtRepository

    @Binds
    abstract fun bindTutorRepository(
        implementation: FirestoreTutorRepository
    ): TutorRepository

    @Binds
    abstract fun bindMarketRepository(
        implementation: FirestoreMarketRepository
    ): MarketRepository

    @Binds
    abstract fun bindKarmaRepository(
        implementation: FirestoreKarmaRepository
    ): KarmaRepository

    @Binds
    abstract fun bindPartnerRepository(
        implementation: FirestorePartnerRepository
    ): PartnerRepository

    @Binds
    abstract fun bindSosRepository(implementation: FirestoreSosRepository): SosRepository

    @Binds
    abstract fun bindCampusAlertRepository(
        implementation: FirestoreCampusAlertRepository
    ): CampusAlertRepository

    @Binds
    abstract fun bindModerationRepository(
        implementation: FirestoreModerationRepository
    ): ModerationRepository

    @Binds
    abstract fun bindAlumniRepository(
        implementation: FirestoreAlumniRepository
    ): AlumniRepository

    @Binds
    abstract fun bindCareerRepository(
        implementation: FirestoreCareerRepository
    ): CareerRepository

    @Binds
    abstract fun bindJobRepository(implementation: FirestoreJobRepository): JobRepository

    @Binds
    abstract fun bindSettingsRepository(
        implementation: FirestoreSettingsRepository
    ): SettingsRepository

    @Binds
    abstract fun bindAccountRepository(
        implementation: FirestoreAccountRepository
    ): AccountRepository
}
