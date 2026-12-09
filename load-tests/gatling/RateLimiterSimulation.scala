package simulations

import io.gatling.core.Predef._
import io.gatling.http.Predef._
import scala.concurrent.duration._

class RateLimiterSimulation extends Simulation {

  val httpProtocol = http
    .baseUrl("http://localhost:8080")
    .header("X-API-Key", "demo-key")

  val scn = scenario("sustained")
    .exec(http("orders").get("/api/orders/1"))

  setUp(
    scn.inject(constantUsersPerSec(40000).during(2.minutes))
  ).protocols(httpProtocol)
    .assertions(
      global.responseTime.percentile(99).lt(2),
      global.failedRequests.percent.lt(0.1)
    )
}
