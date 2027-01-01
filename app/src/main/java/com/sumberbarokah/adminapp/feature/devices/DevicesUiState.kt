package com.sumberbarokah.adminapp.feature.devices

import com.sumberbarokah.adminapp.domain.model.Device
import com.sumberbarokah.adminapp.domain.model.DeviceStatus
import com.sumberbarokah.adminapp.domain.model.Product
import com.sumberbarokah.adminapp.domain.usecase.device.DeviceDetail

enum class DeviceReauthActionType {
    AUTHORIZE,
    SUSPEND,
    REJECT,
    REVOKE,
    RECOVER,
    DELETE,
}

data class DeviceActionDialogState(
    val device: Device,
    val action: DeviceReauthActionType,
    val tenantName: String? = null,
    val reason: String = "",
    val errorMessage: String? = null,
)

data class DeviceTransferDialogState(
    val sourceDevice: Device,
    val eligibleTargets: List<Device>,
    val selectedTargetInternalId: String? = eligibleTargets.firstOrNull()?.id,
    val reason: String = "",
    val errorMessage: String? = null,
) {
    val selectedTarget: Device?
        get() = eligibleTargets.firstOrNull { it.id == selectedTargetInternalId }
}

data class DevicesUiState(
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val allDevices: List<Device> = emptyList(),
    val availableProducts: List<Product> = emptyList(),
    val searchQuery: String = "",
    val productFilter: String? = null,
    val statusFilter: DeviceStatus? = null,
    val selectedDeviceInternalId: String? = null,
    val selectedDetail: DeviceDetail? = null,
    val isDetailLoading: Boolean = false,
    val detailError: String? = null,
    val actionDialogState: DeviceActionDialogState? = null,
    val transferDialogState: DeviceTransferDialogState? = null,
    val isSubmitting: Boolean = false,
    val feedbackMessage: String? = null,
) {
    val filteredDevices: List<Device>
        get() {
            val query = searchQuery.trim().lowercase()
            return allDevices.filter { device ->
                val matchesProduct = productFilter == null || device.productId == productFilter
                val matchesStatus = statusFilter == null || device.status == statusFilter
                val matchesQuery = query.isEmpty() ||
                    device.deviceId.lowercase().contains(query) ||
                    device.tenantId.lowercase().contains(query) ||
                    device.productId.lowercase().contains(query) ||
                    (device.deviceLabel?.lowercase()?.contains(query) == true) ||
                    device.id.lowercase().contains(query)
                matchesProduct && matchesStatus && matchesQuery
            }
        }
}
