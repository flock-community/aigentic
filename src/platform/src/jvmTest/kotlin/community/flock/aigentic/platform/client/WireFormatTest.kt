package community.flock.aigentic.platform.client

import community.flock.aigentic.gateway.wirespec.model.PrimitiveValueDto
import community.flock.aigentic.gateway.wirespec.model.PrimitiveValueStringDto
import community.flock.aigentic.gateway.wirespec.model.ResultDto
import community.flock.aigentic.gateway.wirespec.model.StuckResultDto
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json

class WireFormatTest :
    DescribeSpec({

        it("writes a union member with its serial name as type") {
            Json.encodeToString<ResultDto>(StuckResultDto("no answer")) shouldBe
                """{"type":"StuckResultDto","reason":"no answer"}"""
        }

        it("reads a union member by its type") {
            Json.decodeFromString<PrimitiveValueDto>("""{"type":"PrimitiveValueStringDto","value":"a"}""") shouldBe
                PrimitiveValueStringDto("a")
        }
    })
