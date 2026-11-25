package de.rpicloud.ipv64net.models

import androidx.annotation.StringRes
import de.rpicloud.ipv64net.helper.AppStrings

data class RequestType(
    var icon: Int? = 0,
    var iconColor: Int? = 0,
    @param:StringRes val navigationTitleRes: Int,
    @param:StringRes val errorTitleRes: Int,
    @param:StringRes val errorDescriptionRes: Int,
    var status: Int?
) {
    val navigationTitle: String get() = AppStrings.get(navigationTitleRes)
    val errorTitle: String get() = AppStrings.get(errorTitleRes)
    val errorDescription: String get() = AppStrings.get(errorDescriptionRes)
}
