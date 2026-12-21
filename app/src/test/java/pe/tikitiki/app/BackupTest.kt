package pe.tikitiki.app

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import pe.tikitiki.app.data.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class BackupTest {
    private val p = Profile(name="Prueba",points=listOf(TapPoint(25,25)),zone="R0,0;100,100")
    private fun round(profile: Profile) = ProfileBackup.decode(ProfileBackup.encode(listOf(profile))).single()
    @Test fun ajustes() { assertEquals(p,round(p).copy(id=p.id)) }
    @Test fun identificadorNuevo() { assertNotEquals(p.id,round(p).id) }
    @Test fun rechazaFormato() { assertTrue(runCatching { ProfileBackup.decode("{}") }.isFailure) }
    @Test fun rechazaTamano() { assertTrue(runCatching { ProfileBackup.read(ByteArray(ProfileBackup.MAX_BYTES+1).inputStream()) }.isFailure) }
    @Test fun rechazaZona() { assertTrue(runCatching { round(p.copy(zone="R0,0;0,0")) }.isFailure) }
    @Test fun rechazaIntervalo() { assertTrue(runCatching { round(p.copy(intervalMs=0)) }.isFailure) }
    @Test fun rechazaVacio() { assertTrue(runCatching { round(p.copy(points=emptyList())) }.isFailure) }
    @Test fun recuperaLista() {
        ProfileStore.init(RuntimeEnvironment.getApplication())
        ProfileStore.save(p)
        val before = ProfileStore.profiles.value
        ProfileStore.restore(listOf(round(p)))
        assertEquals(before.size+1,ProfileStore.profiles.value.size)
        ProfileStore.recoverPrevious()
        assertEquals(before,ProfileStore.profiles.value)
    }

    @Test fun conservaManualYDimensiones() {
        val source = p.copy(manual=true,screenWidth=201,screenHeight=201)
        assertEquals(source,round(source).copy(id=p.id))
    }
    @Test fun recuperaAunqueFalleUnaEntrada() {
        val raw = "[{},${p.toJson()},null]"
        assertEquals(listOf(p),ProfileStore.decodeProfiles(raw))
        assertNull(ProfileStore.decodeProfiles("[{}]"))
        assertNull(ProfileStore.decodeProfiles("incompleto"))
        assertEquals(emptyList<Profile>(),ProfileStore.decodeProfiles("[]"))
    }
}
