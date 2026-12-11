package dev.abhay.assistant.voice

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Getting Shruti onto the phone: what each step and each outcome tells the user. */
class ModelGetTest {
    private val shruti = OptionalModel.Shruti

    @Test
    fun eachImportOutcomeSaysWhatToDo() {
        assertThat(ModelGet.after(shruti, ModelStore.Import.Done(shruti.latest), canDelete = true)).isEqualTo(ModelGet.Ready(canDelete = true))
        assertThat((ModelGet.after(shruti, ModelStore.Import.WrongFile, canDelete = false) as ModelGet.Refused).message)
            .isEqualTo("This isn't Shruti's file. Pick shruti.cact (30 MB).")
        assertThat((ModelGet.after(shruti, ModelStore.Import.CutShort, canDelete = false) as ModelGet.Refused).message)
            .isEqualTo("This download isn't finished, or was cut short. Download it again.")
        assertThat((ModelGet.after(shruti, ModelStore.Import.Damaged, canDelete = false) as ModelGet.Refused).message)
            .isEqualTo("This file doesn't match Shruti 1.0: it may be damaged. Download it again.")
        assertThat((ModelGet.after(shruti, ModelStore.Import.Failed("No space left on device"), canDelete = false) as ModelGet.Refused).message)
            .isEqualTo("Couldn't copy it: No space left on device")
    }

    @Test
    fun copyingShowsMegabytes() {
        assertThat(ModelGet.Copying(12_000_000, 29_546_527).line(shruti)).isEqualTo("Copying Shruti… 12 of 30 MB")
        assertThat(ModelGet.Copying(12_000_000, null).line(shruti)).isEqualTo("Copying Shruti… 12 MB")
        assertThat(ModelGet.Copying(12_000_000, 29_546_527).fraction).isWithin(0.001f).of(0.406f)
    }

    @Test
    fun theStartSaysWhereTheFileComesFrom() {
        assertThat(ModelGet.size(shruti)).isEqualTo("30 MB")
        assertThat(ModelGet.START).contains("Ferb has no internet")
        assertThat(ModelGet.CREDIT).isEqualTo("Shruti by Udgam Labs, Apache-2.0")
    }
}
