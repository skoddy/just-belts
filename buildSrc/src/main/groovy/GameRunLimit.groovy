import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters

/**
 * Held by every game run task (client, server, GameTest server, datagen, bench): with maxParallelUsages = 1 Gradle
 * starts at most one of them at a time, also across projects and with parallel execution. Two game runs at once load
 * every core and share run/.
 */
abstract class GameRunLimit implements BuildService<BuildServiceParameters.None> {
}
