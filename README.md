# Elevator Control Simulation

CSE351 Design Patterns term project (option 10).

A building with several elevators, simulated in Java and shown in the browser. Passengers call a
car from any floor and choose where to go. A group controller decides which car goes; the cars
move one floor per tick, open their doors and carry people to their floors, and a display on
every floor shows where each car is. The dispatching algorithm can be switched while the
simulation runs, the algorithms can be compared on the same traffic, and a fire alarm sends every
car to the lobby.

![Web interface](docs/images/web-ui.png)

| Pattern  | Used for |
|----------|----------|
| State    | what a car does in each situation: `IDLE`, `MOVING_UP`, `MOVING_DOWN`, `DOORS_OPEN`, `EMERGENCY` |
| Mediator | `ElevatorController` coordinates the cars and the floor panels, which never talk to each other |
| Strategy | swappable dispatching algorithms: `nearest`, `least-busy`, `direction-aware` |
| Observer | floor displays, statistics and the web page's activity list react to car events |

The design (pattern explanations, trade-offs, mapping table, UML) is in
[docs/DESIGN.md](docs/DESIGN.md).

## Requirements

- JDK 17 or newer (`java -version`)
- Maven 3.8 or newer (`mvn -version`)
- a web browser; no internet connection is needed

## Build, test and run

```bash
mvn package
java -jar target/elevator-sim.jar
```

`mvn package` compiles the code, runs the unit tests and builds `target/elevator-sim.jar`. The
second command starts the simulation and opens <http://localhost:8080>. Stop it with `Ctrl+C`.

| Option | Meaning |
|--------|---------|
| `--port N` | use another port (default 8080), e.g. when 8080 is taken |
| `--no-browser` | do not open the browser automatically |

Only the tests: `mvn test`

Without Maven (macOS/Linux):

```bash
javac -d out $(find src/main/java -name "*.java")
java -cp out:src/main/resources com.elevatorsim.Main
```

## Using the web page

Time moves in **ticks**: in one tick a car travels one floor, and a stop keeps the doors open for
2 ticks.

**Simulation tab**

- **Call a car:** press **↑** or **↓** next to a floor and pick the destination, or use
  *New passengers → One ride*. The letter on the lit button is the car the controller sent.
- **Play / Step / 1×–8×:** run continuously or one tick at a time. Keyboard: `Space` plays or
  pauses, `→` advances one tick.
- **Dispatch:** switch the dispatching algorithm at any moment; it is used for every new call.
- **Building view:** the colour of a car shows its state (grey idle, blue moving, green doors
  open, red emergency). The chips on the right of each floor are that floor's display.
- **New passengers → Traffic:** add random passengers (mixed, morning rush or evening rush). With
  a seed the same passengers can be generated again.
- **Fire alarm:** every car goes to the lobby and is evacuated; calls are blocked until the alarm
  is cleared.
- **Building:** start again with another number of floors, cars or capacity.

**Compare tab:** runs the same passengers with every algorithm, averaged over several seeds, and
shows the result as cards, bar charts and a table. The live simulation is not touched.

![Compare tab](docs/images/compare.png)

**Patterns tab:** the four patterns with their classes and live values from the running
simulation. **Show in simulation** highlights where each pattern acts.

## HTTP API

The page talks to the Java program through this API (form-encoded POST bodies, JSON answers).

| Method and path | Parameters | Effect |
|-----------------|------------|--------|
| `GET /api/state` | | current state as JSON |
| `POST /api/request` | `from`, `to` | a passenger calls a car |
| `POST /api/step` | `ticks` | advance time |
| `POST /api/strategy` | `name` | switch the dispatching algorithm |
| `POST /api/fire` | `active=true` or `false` | fire alarm on / off |
| `POST /api/random` | `count`, `pattern`, `seed` (optional) | add random passengers |
| `POST /api/reset` | `floors`, `elevators`, `capacity` (optional) | new building |
| `GET /api/compare` | `pattern`, `count`, `seed`, `runs` | compare all algorithms |

## Project structure

```
src/main/java/com/elevatorsim/
  Main.java        starts the web server
  core/            Direction, HallCall, Passenger, BuildingConfig, SimulationClock
  elevator/        Elevator and its states                         (State)
  mediator/        ElevatorMediator, ElevatorController, FloorPanel (Mediator)
  strategy/        DispatchStrategy and three algorithms           (Strategy)
  observer/        ElevatorObserver, ElevatorEvent, FloorDisplay,
                   StatisticsCollector                             (Observer)
  simulation/      Simulation (tick loop), ScenarioGenerator, StrategyComparison
  web/             WebServer, SimulationSession, WebEventFeed, Json
src/main/resources/web/   index.html, style.css, app.js (no external libraries)
src/test/java/            127 JUnit 5 tests
docs/                     DESIGN.md, screenshots
```

## Tests

`mvn test` runs 127 JUnit 5 tests: state transitions and timing (`ElevatorStateTest`), the
controller rules (`ElevatorControllerTest`), each algorithm's choice (`DispatchStrategyTest`),
displays and statistics (`ObserverTest`), 72 full simulations where every passenger must arrive
(`SimulationTest`), and the HTTP API (`WebServerTest`, `WebEventFeedTest`, `JsonTest`).

## AI tool usage

See section 9 of [docs/DESIGN.md](docs/DESIGN.md#9-ai-tool-usage).
