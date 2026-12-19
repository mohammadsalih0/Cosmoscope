package app.cosmoscope.core.hips

import app.cosmoscope.core.cache.DiskCache

/** Names of saved tile files. Shared by the tile loader and the offline areas, so both find the same files. */
object TileDiskKeys {
    fun prefix(surveyId: String): String = DiskCache.sanitize(surveyId) + "/"
    fun tile(survey: HipsSurvey, key: TileKey): String = prefix(survey.id) + "${key.order}_${key.ipix}.${survey.tileFormat.extension}"
    fun allsky(survey: HipsSurvey): String = prefix(survey.id) + "Allsky_${AllskyLayout.ORDER}.${survey.tileFormat.extension}"
}
