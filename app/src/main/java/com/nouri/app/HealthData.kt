@file:OptIn(androidx.health.connect.client.feature.ExperimentalPersonalHealthRecordApi::class, androidx.health.connect.client.feature.ExperimentalMindfulnessSessionApi::class)
package com.nouri.app

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.request.*
import androidx.health.connect.client.time.TimeRangeFilter
import kotlinx.coroutines.CancellationException
import java.time.*
import kotlin.reflect.KClass

internal val healthTypes: List<KClass<out Record>> = listOf(
    ActiveCaloriesBurnedRecord::class, BasalBodyTemperatureRecord::class, BasalMetabolicRateRecord::class,
    BloodGlucoseRecord::class, BloodPressureRecord::class, BodyFatRecord::class, BodyTemperatureRecord::class,
    BodyWaterMassRecord::class, BoneMassRecord::class, CervicalMucusRecord::class, CyclingPedalingCadenceRecord::class,
    DistanceRecord::class, ElevationGainedRecord::class, ExerciseSessionRecord::class, FloorsClimbedRecord::class,
    HeartRateRecord::class, HeartRateVariabilityRmssdRecord::class, HeightRecord::class, HydrationRecord::class,
    IntermenstrualBleedingRecord::class, LeanBodyMassRecord::class, MenstruationFlowRecord::class, MenstruationPeriodRecord::class,
    MindfulnessSessionRecord::class, NutritionRecord::class, OvulationTestRecord::class, OxygenSaturationRecord::class,
    PlannedExerciseSessionRecord::class, PowerRecord::class, RespiratoryRateRecord::class, RestingHeartRateRecord::class,
    SexualActivityRecord::class, SleepSessionRecord::class, SpeedRecord::class, SkinTemperatureRecord::class,
    StepsCadenceRecord::class, StepsRecord::class, TotalCaloriesBurnedRecord::class, Vo2MaxRecord::class,
    WeightRecord::class, WheelchairPushesRecord::class
)
internal fun KClass<out Record>.healthLabel() = simpleName.orEmpty().removeSuffix("Record").replace(Regex("([a-z])([A-Z])"), "$1 $2")
internal val medicalTypes = listOf("Vaccines", "Allergies & intolerances", "Pregnancy", "Social history", "Vital signs",
    "Laboratory results", "Conditions", "Procedures", "Medications", "Personal details", "Practitioner details", "Visits")
internal val medicalPermissions = listOf(
    HealthPermission.PERMISSION_READ_MEDICAL_DATA_VACCINES,
    HealthPermission.PERMISSION_READ_MEDICAL_DATA_ALLERGIES_INTOLERANCES,
    HealthPermission.PERMISSION_READ_MEDICAL_DATA_PREGNANCY,
    HealthPermission.PERMISSION_READ_MEDICAL_DATA_SOCIAL_HISTORY,
    HealthPermission.PERMISSION_READ_MEDICAL_DATA_VITAL_SIGNS,
    HealthPermission.PERMISSION_READ_MEDICAL_DATA_LABORATORY_RESULTS,
    HealthPermission.PERMISSION_READ_MEDICAL_DATA_CONDITIONS,
    HealthPermission.PERMISSION_READ_MEDICAL_DATA_PROCEDURES,
    HealthPermission.PERMISSION_READ_MEDICAL_DATA_MEDICATIONS,
    HealthPermission.PERMISSION_READ_MEDICAL_DATA_PERSONAL_DETAILS,
    HealthPermission.PERMISSION_READ_MEDICAL_DATA_PRACTITIONER_DETAILS,
    HealthPermission.PERMISSION_READ_MEDICAL_DATA_VISITS
)

internal data class HealthPage(val records: List<String>, val next: String?)
internal data class HealthSummary(val date: LocalDate? = null, val nutrition: Double? = null, val steps: Long? = null,
    val burned: Double? = null, val weight: Double? = null, val height: Double? = null,
    val weightAt: Instant? = null, val heightAt: Instant? = null, val message: String? = null)

internal class HealthData(private val context: Context) {
    val status get() = HealthConnectClient.getSdkStatus(context)
    val client get() = HealthConnectClient.getOrCreate(context)
    fun feature(feature: Int) = status == HealthConnectClient.SDK_AVAILABLE &&
        client.features.getFeatureStatus(feature) == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
    fun supported(type: KClass<out Record>): Boolean = when (type) {
        SkinTemperatureRecord::class -> feature(HealthConnectFeatures.FEATURE_SKIN_TEMPERATURE)
        PlannedExerciseSessionRecord::class -> feature(HealthConnectFeatures.FEATURE_PLANNED_EXERCISE)
        MindfulnessSessionRecord::class -> feature(HealthConnectFeatures.FEATURE_MINDFULNESS_SESSION)
        else -> true
    }
    fun permissions(): Set<String> = healthTypes.filter(::supported).map(HealthPermission::getReadPermission).toSet()
    suspend fun granted() = if (status == HealthConnectClient.SDK_AVAILABLE) client.permissionController.getGrantedPermissions() else emptySet()
    suspend fun page(type: KClass<out Record>, start: LocalDate, end: LocalDate, token: String?): HealthPage {
        val response = client.readRecords(ReadRecordsRequest(type,
            TimeRangeFilter.between(start.atStartOfDay(ZoneId.systemDefault()).toInstant(), end.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant()),
            ascendingOrder = false, pageSize = 50, pageToken = token))
        return HealthPage(response.records.map { it.toString() }, response.pageToken)
    }
    suspend fun medicalPage(index: Int, token: String?): HealthPage {
        val request = if (token == null) ReadMedicalResourcesInitialRequest(index + 1, emptySet(), 50)
            else ReadMedicalResourcesPageRequest(token, 50)
        val response = client.readMedicalResources(request)
        return HealthPage(response.medicalResources.map { "Source: ${it.dataSourceId}\n${it.fhirResource.data}" }, response.nextPageToken)
    }
    suspend fun summary(date: LocalDate): HealthSummary {
        if (status != HealthConnectClient.SDK_AVAILABLE) return HealthSummary(date, message = "Connect Health Connect in the Health tab.")
        val grants = granted()
        val range = TimeRangeFilter.between(date.atStartOfDay(ZoneId.systemDefault()).toInstant(), date.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant())
        val issues = mutableListOf<String>()
        suspend fun <T> safely(label: String, action: suspend () -> T): T? = try { action() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { issues += "$label unavailable; check permissions, date range or retry."; null }
        suspend fun <T: Record> latest(type: KClass<T>): T? {
            if (HealthPermission.getReadPermission(type) !in grants) return null
            val start = if (HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in grants) Instant.EPOCH else Instant.now().minus(Duration.ofDays(29))
            return safely(type.healthLabel()) { client.readRecords(ReadRecordsRequest(type, TimeRangeFilter.between(start, Instant.now()), ascendingOrder = false, pageSize = 1)).records.firstOrNull() }
        }
        val weight = latest(WeightRecord::class)
        val height = latest(HeightRecord::class)
        val nutrition = if (HealthPermission.getReadPermission(NutritionRecord::class) in grants) safely("Nutrition") {
            client.aggregate(AggregateRequest(setOf(NutritionRecord.ENERGY_TOTAL), range))[NutritionRecord.ENERGY_TOTAL]?.inKilocalories
        } else null
        val steps = if (HealthPermission.getReadPermission(StepsRecord::class) in grants) safely("Steps") {
            client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), range))[StepsRecord.COUNT_TOTAL]
        } else null
        val burned = if (HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class) in grants) safely("Energy burned") {
            client.aggregate(AggregateRequest(setOf(TotalCaloriesBurnedRecord.ENERGY_TOTAL), range))[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories
        } else null
        return HealthSummary(date, nutrition, steps, burned, weight?.weight?.inKilograms, height?.height?.inMeters?.times(100),
            weight?.time, height?.time, issues.takeIf { it.isNotEmpty() }?.joinToString("\n"))
    }
}
