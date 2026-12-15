package app.localwealth.core.database

import androidx.room.TypeConverter
import app.localwealth.core.model.CurrencyCode
import java.time.Instant
import java.time.LocalDate

internal class Converters {
    @TypeConverter fun instantToLong(v: Instant?): Long? = v?.toEpochMilli()
    @TypeConverter fun longToInstant(v: Long?): Instant? = v?.let(Instant::ofEpochMilli)
    @TypeConverter fun dateToString(v: LocalDate?): String? = v?.toString()
    @TypeConverter fun stringToDate(v: String?): LocalDate? = v?.let(LocalDate::parse)
    @TypeConverter fun currencyToString(v: CurrencyCode): String = v.name
    @TypeConverter fun stringToCurrency(v: String): CurrencyCode = CurrencyCode.valueOf(v)
}
