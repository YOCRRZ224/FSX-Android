
FSX Architecture
Developer: Renomerx (@renomerx)

Layers
Presentation -> ViewModel -> Domain (Use Cases) -> Data -> Device

Stack
UI: Jetpack Compose + Material 3
DI: Hilt
Async: Coroutines + Flow
Database: Room
Preferences: DataStore
Playback: Media3 / ExoPlayer
Images: Coil 3
Background: WorkManager
Network: Ktor (providers only)
Module Structure
app/ - Entry point
core/ - Shared infrastructure
feature/ - Feature screens
provider/ - Pluggable service providers