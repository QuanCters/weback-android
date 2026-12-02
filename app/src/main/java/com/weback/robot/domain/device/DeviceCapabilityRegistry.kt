package com.weback.robot.domain.device

import com.weback.robot.domain.model.DeviceCapabilityCategory

/** Describes the software path for this selection. Transport admission and operator consent are separate. */
enum class CapabilitySource { SIMULATOR, LOCAL_READ_ONLY, CLOUD_PILOT }
enum class CapabilitySupport { SUPPORTED, UNSUPPORTED, UNKNOWN }
enum class ProductOperation { READ_LOCAL_MAP, OBSERVE_PILOT_TELEMETRY, CLEANING_CONTROL }

enum class SimulatorModeModel { STANDARD, AUTOMATIC_ONLY, UNKNOWN }

enum class SimulatorCleaningMode(val key: Int, val requiresDock: Boolean) {
    AUTOMATIC(11, false), SPOT(31, true)
}

data class CapabilityDescriptor(
    val operation: ProductOperation,
    val source: CapabilitySource,
    val support: CapabilitySupport,
    val modelScope: String,
    val firmwareScope: String,
    val transport: String,
    val evidence: String
)

class DeviceCapabilityRegistry private constructor(
    val source: CapabilitySource,
    private val family: DeviceCapabilityCategory,
    private val rapidoR8s: Boolean
) {
    fun allows(operation: ProductOperation): Boolean = describe(operation).support == CapabilitySupport.SUPPORTED

    fun modeChoices(model: SimulatorModeModel): List<SimulatorCleaningMode> {
        if (source != CapabilitySource.SIMULATOR) return emptyList()
        return when (model) {
            SimulatorModeModel.STANDARD -> SimulatorCleaningMode.entries
            SimulatorModeModel.AUTOMATIC_ONLY -> listOf(SimulatorCleaningMode.AUTOMATIC)
            SimulatorModeModel.UNKNOWN -> emptyList()
        }
    }

    fun describe(operation: ProductOperation): CapabilityDescriptor {
        val support = when (source) {
            CapabilitySource.SIMULATOR -> if (operation == ProductOperation.CLEANING_CONTROL)
                CapabilitySupport.SUPPORTED else CapabilitySupport.UNSUPPORTED
            CapabilitySource.LOCAL_READ_ONLY -> when {
                operation != ProductOperation.READ_LOCAL_MAP -> CapabilitySupport.UNSUPPORTED
                rapidoR8s -> CapabilitySupport.SUPPORTED
                else -> CapabilitySupport.UNKNOWN
            }
            CapabilitySource.CLOUD_PILOT -> when {
                operation != ProductOperation.OBSERVE_PILOT_TELEMETRY -> CapabilitySupport.UNSUPPORTED
                family == DeviceCapabilityCategory.UNKNOWN -> CapabilitySupport.UNKNOWN
                family == DeviceCapabilityCategory.LASER_SLAM -> CapabilitySupport.SUPPORTED
                else -> CapabilitySupport.UNSUPPORTED
            }
        }
        return when (source) {
            CapabilitySource.SIMULATOR -> CapabilityDescriptor(operation, source, support, "Simulator",
                "Not applicable", "In-process", "FCT-002")
            CapabilitySource.LOCAL_READ_ONLY -> CapabilityDescriptor(operation, source, support,
                if (rapidoR8s) "Rapido R8S" else family.name, "Unverified", "Receive-only HOSLAM", "LOC-001")
            CapabilitySource.CLOUD_PILOT -> CapabilityDescriptor(operation, source, support, family.name,
                "Unverified", "Read-only pilot WebSocket", "FCT-004")
        }
    }

    companion object {
        val simulator = DeviceCapabilityRegistry(CapabilitySource.SIMULATOR, DeviceCapabilityCategory.UNKNOWN, false)

        fun local(subType: String?): DeviceCapabilityRegistry {
            val model = DeviceCapabilityClassifier.classify(subType)
            return DeviceCapabilityRegistry(CapabilitySource.LOCAL_READ_ONLY, model.category,
                model.normalizedSubType == "rapido-r8s-")
        }

        fun pilot(subType: String?): DeviceCapabilityRegistry = DeviceCapabilityRegistry(
            CapabilitySource.CLOUD_PILOT, DeviceCapabilityClassifier.classify(subType).category, false)
    }
}
