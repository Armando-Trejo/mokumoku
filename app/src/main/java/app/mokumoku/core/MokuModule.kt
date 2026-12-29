package app.mokumoku.core

import android.app.Application
import app.mokumoku.data.AdminRepository
import app.mokumoku.data.Avatars
import app.mokumoku.data.CanonicalResolver
import app.mokumoku.data.Cloud
import app.mokumoku.data.Covers
import app.mokumoku.data.Discovery
import app.mokumoku.data.FamousWorks
import app.mokumoku.data.FirstReads
import app.mokumoku.data.Groups
import app.mokumoku.data.LibrarySync
import app.mokumoku.data.MokuStore
import app.mokumoku.data.NewChapters
import app.mokumoku.data.ReadingLog
import app.mokumoku.data.Rereads
import app.mokumoku.data.SameWorks
import app.mokumoku.data.SocialRepository
import app.mokumoku.data.SourceSetup
import app.mokumoku.data.TitleIndex
import app.mokumoku.data.Traces
import app.mokumoku.data.UseStats
import app.mokumoku.data.WorkKinds
import app.mokumoku.data.WorkOpener
import app.mokumoku.source.ChapterLending
import app.mokumoku.source.EditionFinder
import app.mokumoku.source.SourceSwitcher
import app.mokumoku.source.SourceWindows
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import uy.kohesive.injekt.api.InjektModule
import uy.kohesive.injekt.api.InjektRegistrar
import uy.kohesive.injekt.api.addSingletonFactory
import uy.kohesive.injekt.api.get

class MokuModule(private val app: Application) : InjektModule {
    override fun InjektRegistrar.registerInjectables() {
        addSingletonFactory { MokuPreferences(get(), get(), get()) }
        addSingletonFactory { NewChapters(get(), get(), get(), get()) }
        addSingletonFactory { MokuStore(app, get()) }
        addSingletonFactory { Cloud(app) }
        addSingletonFactory { Avatars(app, get()) }
        addSingletonFactory { Covers(app, get(), get()) }
        addSingletonFactory { CanonicalResolver(get(), get()) }
        addSingletonFactory { DataUse(app, get()) }
        addSingletonFactory { TitleIndex(app) }
        addSingletonFactory { WorkKinds(get()) }
        addSingletonFactory { SocialRepository(get(), get(), get()) }
        addSingletonFactory { SameWorks(get(), get(), get(), get(), get(), get(), get()) }
        addSingletonFactory { FirstReads(get<PreferenceStore>().getStringSet(Preference.appStateKey("moku_first_reads"), emptySet())) }
        addSingletonFactory { ReadingLog(get(), get(), get(), get(), get()) }
        addSingletonFactory { Rereads(get<PreferenceStore>().getStringSet(Preference.appStateKey("moku_rereads"), emptySet())) }
        addSingletonFactory { Traces(get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
        addSingletonFactory { UseStats(get(), get(), get(), get(), get(), get()) }
        addSingletonFactory { AdminRepository(get(), get(), get(), get()) }
        addSingletonFactory { Groups(get(), get(), get(), get(), get(), get()) }
        addSingletonFactory { LibrarySync(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
        addSingletonFactory { WorkOpener(get(), get(), get()) }
        addSingletonFactory { SourceSetup(get(), get(), get(), get(), get(), get(), get()) }
        addSingletonFactory { Discovery(get(), get(), get(), get(), get()) }
        addSingletonFactory { FamousWorks(get(), get(), get(), get(), get(), get(), get(), get()) }
        addSingletonFactory { ChapterLending(get(), get(), get()) }
        addSingletonFactory { EditionFinder(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
        addSingletonFactory { SourceWindows(app, get()) }
        addSingletonFactory { SourceSwitcher(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    }
}
