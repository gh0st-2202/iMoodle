package onion.gh0st.iMoodle.inyectores

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import onion.gh0st.iMoodle.api.moodle.auth.CasCookieStore
import onion.gh0st.iMoodle.api.moodle.auth.MoodleAuthRepository
import onion.gh0st.iMoodle.api.moodle.auth.MoodleSessionProvider
import onion.gh0st.iMoodle.api.moodle.auth.SessionApiProvider
import onion.gh0st.iMoodle.api.moodle.repository.MoodleAssignmentRepository
import onion.gh0st.iMoodle.api.moodle.repository.MoodleAssignmentSubmissionRepository
import onion.gh0st.iMoodle.api.moodle.repository.MoodleCalendarRepository
import onion.gh0st.iMoodle.api.moodle.repository.MoodleCompletionRepository
import onion.gh0st.iMoodle.api.moodle.repository.MoodleCourseRepository
import onion.gh0st.iMoodle.api.moodle.repository.MoodleForumRepository
import onion.gh0st.iMoodle.api.moodle.repository.MoodleGlossaryRepository
import onion.gh0st.iMoodle.api.moodle.repository.MoodleGradeRepository
import onion.gh0st.iMoodle.api.moodle.repository.MoodleMessageRepository
import onion.gh0st.iMoodle.api.moodle.repository.MoodleQuizRepository
import onion.gh0st.iMoodle.api.moodle.repository.MoodleSubmissionCommentsRepository
import onion.gh0st.iMoodle.api.moodle.repository.MoodleWikiRepository
import onion.gh0st.iMoodle.api.pasen.repository.PasenScheduleRepository
import onion.gh0st.iMoodle.api.pasen.repository.PasenTwoFactorManager
import onion.gh0st.iMoodle.api.pasen.repository.PasenGradeRepository as ApiPasenGradeRepository
import onion.gh0st.iMoodle.api.pasen.repository.PasenAttendanceRepository as ApiPasenAttendanceRepository
import onion.gh0st.iMoodle.api.pasen.repository.PasenEvaluableActsRepository as ApiPasenEvaluableActsRepository
import onion.gh0st.iMoodle.api.pasen.repository.PasenUserProfileRepository
import onion.gh0st.iMoodle.data.auth.EncryptedCasCookieStore
import onion.gh0st.iMoodle.data.auth.EncryptedCredentialsStore
import onion.gh0st.iMoodle.data.auth.EncryptedTokenStore
import onion.gh0st.iMoodle.data.auth.SharedPrefsBiometricLockRepository
import onion.gh0st.iMoodle.data.files.AndroidCourseArchiveWriter
import onion.gh0st.iMoodle.data.files.AndroidCourseFileCache
import onion.gh0st.iMoodle.data.files.AndroidExternalFileOpener
import onion.gh0st.iMoodle.data.files.AndroidFileDownloader
import onion.gh0st.iMoodle.data.favourites.LocalFavouritesRepository
import onion.gh0st.iMoodle.data.session.DefaultSessionRepository
import onion.gh0st.iMoodle.data.web.AndroidWebViewSessionCleaner
import onion.gh0st.iMoodle.data.web.DefaultWebCookieRefresher
import onion.gh0st.iMoodle.data.update.AndroidApkInstaller
import onion.gh0st.iMoodle.data.update.GitHubUpdateRepository
import onion.gh0st.iMoodle.data.web.DefaultWebSessionRepository
import onion.gh0st.iMoodle.data.web.WebViewSessionCleaner
import onion.gh0st.iMoodle.domain.repository.assignment.AssignmentRepository
import onion.gh0st.iMoodle.domain.repository.assignment.AssignmentSubmissionRepository
import onion.gh0st.iMoodle.domain.repository.assignment.SubmissionCommentsRepository
import onion.gh0st.iMoodle.domain.repository.calendar.CalendarRepository
import onion.gh0st.iMoodle.domain.repository.completion.CompletionRepository
import onion.gh0st.iMoodle.domain.repository.course.CourseRepository
import onion.gh0st.iMoodle.domain.repository.course.FavouritesRepository
import onion.gh0st.iMoodle.domain.repository.file.CourseArchiveWriter
import onion.gh0st.iMoodle.domain.repository.file.CourseFileCache
import onion.gh0st.iMoodle.domain.repository.file.ExternalFileOpener
import onion.gh0st.iMoodle.domain.repository.file.FileDownloader
import onion.gh0st.iMoodle.domain.repository.forum.ForumRepository
import onion.gh0st.iMoodle.domain.repository.glossary.GlossaryRepository
import onion.gh0st.iMoodle.domain.repository.grade.GradeRepository
import onion.gh0st.iMoodle.domain.repository.message.MessageRepository
import onion.gh0st.iMoodle.domain.repository.pasen.PasenGradeRepository as DomainPasenGradeRepository
import onion.gh0st.iMoodle.domain.repository.pasen.PasenAttendanceRepository as DomainPasenAttendanceRepository
import onion.gh0st.iMoodle.domain.repository.pasen.PasenEvaluableActsRepository as DomainPasenEvaluableActsRepository
import onion.gh0st.iMoodle.domain.repository.pasen.PasenTwoFactorRepository
import onion.gh0st.iMoodle.domain.repository.notification.ContentUpdateNotifier
import onion.gh0st.iMoodle.domain.repository.notification.NotificationScheduler
import onion.gh0st.iMoodle.domain.repository.sync.BackgroundSyncScheduler
import onion.gh0st.iMoodle.domain.repository.quiz.QuizRepository
import onion.gh0st.iMoodle.domain.repository.schedule.ScheduleRepository
import onion.gh0st.iMoodle.domain.repository.session.AuthRepository
import onion.gh0st.iMoodle.domain.repository.session.BiometricLockRepository
import onion.gh0st.iMoodle.domain.repository.session.CredentialsStore
import onion.gh0st.iMoodle.domain.repository.session.SessionRepository
import onion.gh0st.iMoodle.domain.repository.session.TokenStore
import onion.gh0st.iMoodle.domain.repository.session.UserProfileRepository
import onion.gh0st.iMoodle.domain.repository.update.ApkInstaller
import onion.gh0st.iMoodle.domain.repository.update.UpdateRepository
import onion.gh0st.iMoodle.domain.repository.web.WebCookieRefresher
import onion.gh0st.iMoodle.domain.repository.web.WebSessionRepository
import onion.gh0st.iMoodle.domain.repository.wiki.WikiRepository
import onion.gh0st.iMoodle.notifications.AndroidContentUpdateNotifier
import onion.gh0st.iMoodle.notifications.DefaultNotificationScheduler
import onion.gh0st.iMoodle.notifications.WorkManagerBackgroundSyncScheduler
import javax.inject.Singleton

/**
 * Módulo de Hilt que enlaza cada contrato del dominio con su
 * implementación concreta de la capa de datos.
 *
 * ## Para qué sirve
 *
 * Los ViewModels y casos de uso piden interfaces (`CourseRepository`,
 * `TokenStore`…) y no saben quién las implementa. Aquí se declara, una vez,
 * qué clase concreta se entrega para cada interfaz. Cambiar de
 * implementación (por ejemplo, otra forma de guardar las credenciales) solo
 * requiere tocar este fichero.
 *
 * Todas las vinculaciones son `@Singleton`: hay una única instancia en toda
 * la app.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {

    /**
     * Vincula el contrato [AuthRepository] con su implementación real,
     * [MoodleAuthRepository]. Hilt inyecta esta última cada vez que se pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindAuthRepository(impl: MoodleAuthRepository): AuthRepository

    /**
     * Vincula el contrato [TokenStore] con su implementación real,
     * [EncryptedTokenStore]. Hilt inyecta esta última cada vez que se pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindTokenStore(impl: EncryptedTokenStore): TokenStore

    /**
     * Vincula el almacén de cookies del CAS con su implementación
     * cifrada. Es lo que permite refrescar el token tras reiniciar la
     * app sin repetir el login completo.
     */
    @Binds @Singleton
    abstract fun bindCasCookieStore(impl: EncryptedCasCookieStore): CasCookieStore

    /**
     * Vincula el contrato [SessionRepository] con su implementación real,
     * [DefaultSessionRepository]. Hilt inyecta esta última cada vez que se pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindSessionRepository(impl: DefaultSessionRepository): SessionRepository

    /**
     * Vincula la limpieza de cookies, almacenamiento y caché del
     * `WebView` con su implementación sobre las APIs de Android.
     */
    @Binds @Singleton
    abstract fun bindWebViewSessionCleaner(
        impl: AndroidWebViewSessionCleaner,
    ): WebViewSessionCleaner

    /**
     * Vincula el contrato [CourseArchiveWriter] con la implementación
     * que descarga los archivos y construye el ZIP de exportación.
     */
    @Binds @Singleton
    abstract fun bindCourseArchiveWriter(
        impl: AndroidCourseArchiveWriter,
    ): CourseArchiveWriter

    /**
     * Vincula el contrato [CourseFileCache] con la implementación que
     * descarga los archivos no renderizables a la caché temporal.
     */
    @Binds @Singleton
    abstract fun bindCourseFileCache(
        impl: AndroidCourseFileCache,
    ): CourseFileCache

    /**
     * Vincula el contrato [ExternalFileOpener] con la implementación
     * que entrega el archivo a una app externa mediante `FileProvider`.
     */
    @Binds @Singleton
    abstract fun bindExternalFileOpener(
        impl: AndroidExternalFileOpener,
    ): ExternalFileOpener

    /**
     * Vincula el contrato [FileDownloader] con la implementación que
     * guarda los archivos en Descargas mediante `DownloadManager`.
     */
    @Binds @Singleton
    abstract fun bindFileDownloader(
        impl: AndroidFileDownloader,
    ): FileDownloader

    /**
     * Vincula el contrato [CourseRepository] con su implementación real,
     * [MoodleCourseRepository]. Hilt inyecta esta última cada vez que se pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindCourseRepository(impl: MoodleCourseRepository): CourseRepository

    /**
     * Vincula el contrato [CalendarRepository] con su implementación real,
     * [MoodleCalendarRepository]. Hilt inyecta esta última cada vez que se pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindCalendarRepository(impl: MoodleCalendarRepository): CalendarRepository

    /**
     * Vincula el contrato [AssignmentRepository] con su implementación real,
     * [MoodleAssignmentRepository]. Hilt inyecta esta última cada vez que se pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindAssignmentRepository(impl: MoodleAssignmentRepository): AssignmentRepository

    /**
     * Vincula el contrato [AssignmentSubmissionRepository] con su implementación real,
     * [MoodleAssignmentSubmissionRepository]. Hilt inyecta esta última cada vez que se pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindAssignmentSubmissionRepository(
        impl: MoodleAssignmentSubmissionRepository,
    ): AssignmentSubmissionRepository

    /**
     * Vincula el contrato [ForumRepository] con su implementación real,
     * [MoodleForumRepository]. Hilt inyecta esta última cada vez que se pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindForumRepository(impl: MoodleForumRepository): ForumRepository

    /**
     * Vincula el contrato [GlossaryRepository] con su implementación real,
     * [MoodleGlossaryRepository]. Hilt inyecta esta última cada vez que se pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindGlossaryRepository(impl: MoodleGlossaryRepository): GlossaryRepository

    /**
     * Vincula el contrato [WikiRepository] con su implementación real,
     * [MoodleWikiRepository]. Hilt inyecta esta última cada vez que se pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindWikiRepository(impl: MoodleWikiRepository): WikiRepository

    /**
     * Vincula el contrato [QuizRepository] con su implementación real,
     * [MoodleQuizRepository]. Hilt inyecta esta última cada vez que se
     * pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindQuizRepository(impl: MoodleQuizRepository): QuizRepository

    /**
     * Vincula el contrato [CredentialsStore] con su implementación real,
     * [EncryptedCredentialsStore]. Hilt inyecta esta última cada vez que se pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindCredentialsStore(impl: EncryptedCredentialsStore): CredentialsStore

    @Binds @Singleton
    abstract fun bindBiometricLockRepository(
        impl: SharedPrefsBiometricLockRepository,
    ): BiometricLockRepository

    /**
     * Vincula el contrato [ScheduleRepository] con su implementación real,
     * [PasenScheduleRepository]. Hilt inyecta esta última cada vez que se pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindScheduleRepository(impl: PasenScheduleRepository): ScheduleRepository

    /**
     * Vincula el contrato [UserProfileRepository] con su implementación real,
     * [PasenUserProfileRepository]. Hilt inyecta esta última cada vez que se pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindUserProfileRepository(impl: PasenUserProfileRepository): UserProfileRepository

    /**
     * Vincula el contrato [SessionApiProvider] con su implementación real,
     * [DefaultSessionRepository]. Hilt inyecta esta última cada vez que se pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindSessionApiProvider(impl: DefaultSessionRepository): SessionApiProvider

    /**
     * Vincula el contrato [MoodleSessionProvider] con su implementación real,
     * [DefaultSessionRepository]. Hilt inyecta esta última cada vez que se pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindMoodleSessionProvider(impl: DefaultSessionRepository): MoodleSessionProvider

    /**
     * Vincula el contrato [WebSessionRepository] con su implementación
     * real, [DefaultWebSessionRepository]. Traduce la sesión de OkHttp a
     * un modelo de dominio que la UI del `WebView` puede consumir.
     */
    @Binds @Singleton
    abstract fun bindWebSessionRepository(
        impl: DefaultWebSessionRepository,
    ): WebSessionRepository

    @Binds @Singleton
    abstract fun bindWebCookieRefresher(
        impl: DefaultWebCookieRefresher,
    ): WebCookieRefresher

    /**
     * Vincula el contrato [NotificationScheduler] con su implementación real,
     * [DefaultNotificationScheduler]. Hilt inyecta esta última cada vez que se pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindNotificationScheduler(impl: DefaultNotificationScheduler): NotificationScheduler

    /**
     * Vincula el contrato [UpdateRepository] con su implementación real,
     * [GitHubUpdateRepository]. Hilt inyecta esta última cada vez que se pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindUpdateRepository(impl: GitHubUpdateRepository): UpdateRepository

    /**
     * Vincula el contrato [ApkInstaller] con su implementación real,
     * [AndroidApkInstaller]. Entrega el APK descargado al instalador de
     * paquetes del sistema sin que la UI conozca `Intent` ni
     * `FileProvider`.
     */
    @Binds @Singleton
    abstract fun bindApkInstaller(impl: AndroidApkInstaller): ApkInstaller

    /**
     * Vincula el contrato [FavouritesRepository] con su implementación real,
     * [LocalFavouritesRepository]. Hilt inyecta esta última cada vez que se pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindFavouritesRepository(impl: LocalFavouritesRepository): FavouritesRepository

    /**
     * Vincula el contrato [SubmissionCommentsRepository] con su implementación real,
     * [MoodleSubmissionCommentsRepository]. Hilt inyecta esta última cada vez que se pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindSubmissionCommentsRepository(
        impl: MoodleSubmissionCommentsRepository,
    ): SubmissionCommentsRepository

    /**
     * Vincula el contrato [GradeRepository] con su implementación real,
     * [MoodleGradeRepository]. Hilt inyecta esta última cada vez que se pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindGradeRepository(impl: MoodleGradeRepository): GradeRepository

    /**
     * Vincula el contrato [MessageRepository] con su implementación
     * real, [MoodleMessageRepository].
     */
    @Binds @Singleton
    abstract fun bindMessageRepository(impl: MoodleMessageRepository): MessageRepository

    /**
     * Vincula el publicador de novedades con su implementación de
     * Android.
     */
    @Binds @Singleton
    abstract fun bindContentUpdateNotifier(
        impl: AndroidContentUpdateNotifier,
    ): ContentUpdateNotifier

    /**
     * Vincula el programador de la sincronización periódica con
     * `WorkManager`.
     */
    @Binds @Singleton
    abstract fun bindBackgroundSyncScheduler(
        impl: WorkManagerBackgroundSyncScheduler,
    ): BackgroundSyncScheduler

    /**
     * Vincula el contrato [CompletionRepository] con su implementación real,
     * [MoodleCompletionRepository]. Hilt inyecta esta última cada vez que se pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindCompletionRepository(impl: MoodleCompletionRepository): CompletionRepository

    /**
     * Vincula el contrato [DomainPasenGradeRepository] con su implementación real,
     * [ApiPasenGradeRepository]. Hilt inyecta esta última cada vez que se pide la interfaz.
     */
    @Binds @Singleton
    abstract fun bindPasenGradeRepository(impl: ApiPasenGradeRepository): DomainPasenGradeRepository

    /**
     * Vincula el contrato [DomainPasenAttendanceRepository] con su
     * implementación real, [ApiPasenAttendanceRepository].
     */
    @Binds @Singleton
    abstract fun bindPasenAttendanceRepository(
        impl: ApiPasenAttendanceRepository,
    ): DomainPasenAttendanceRepository

    /**
     * Vincula el contrato [DomainPasenEvaluableActsRepository] con su
     * implementación real, [ApiPasenEvaluableActsRepository].
     */
    @Binds @Singleton
    abstract fun bindPasenEvaluableActsRepository(
        impl: ApiPasenEvaluableActsRepository,
    ): DomainPasenEvaluableActsRepository

    /**
     * Vincula el contrato de doble factor de iPasen con la
     * implementación que usa el cliente HTTP y la sesión compartida.
     */
    @Binds @Singleton
    abstract fun bindPasenTwoFactorRepository(
        impl: PasenTwoFactorManager,
    ): PasenTwoFactorRepository
}
