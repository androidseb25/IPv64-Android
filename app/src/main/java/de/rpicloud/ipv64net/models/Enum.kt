package de.rpicloud.ipv64net.models

import de.rpicloud.ipv64net.R

enum class LaunchScreens {
    LOGIN, MAIN, BIOMETRIC
}

enum class RequestTyp(val type: RequestType) {
    TooManyRequests(RequestType(
        R.drawable.cloud_sync_24px,
        R.color.ipv64_orange,
        R.string.app_req_information,
        R.string.app_req_toomanyrequests_title,
        R.string.app_req_toomanyrequests_text,
        429
    )),
    UpdateCoolDown(RequestType(
        R.drawable.bolt_24px,
        R.color.ipv64_orange,
        R.string.app_req_information,
        R.string.app_req_updatecooldown_title,
        R.string.app_req_updatecooldown_text,
        429
    )),
    DomainNotAvailable(RequestType(
        R.drawable.cloud_off_24px,
        R.color.ipv64_red,
        R.string.app_req_error,
        R.string.app_req_domainnotavailable_title,
        R.string.app_req_domainnotavailable_text,
        403
    )),
    UnAuthorized(RequestType(
        R.drawable.error_24px,
        R.color.ipv64_red,
        R.string.app_req_failed,
        R.string.app_req_unauthorized_title,
        R.string.app_req_unauthorized_text,
        401
    )),
    DomainLimitReached(RequestType(
        R.drawable.cloud_off_24px,
        R.color.ipv64_red,
        R.string.app_req_failed,
        R.string.app_req_domainlimitreached_title,
        R.string.app_req_domainlimitreached_text,
        403
    )),
    DomainRulesNotCreated(RequestType(
        R.drawable.cloud_off_24px,
        R.color.ipv64_red,
        R.string.app_req_failed,
        R.string.app_req_domainrulesnotcreated_title,
        R.string.app_req_domainrulesnotcreated_text,
        403
    )),
    WebsiteRequestFailed(RequestType(
        R.drawable.bolt_24px,
        R.color.ipv64_red,
        R.string.app_req_failed,
        R.string.app_req_websiterequestfailed_title,
        R.string.app_req_websiterequestfailed_text,
        500
    ))
}
