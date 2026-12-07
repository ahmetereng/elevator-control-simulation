# Development notes

Notes from the development side for the design report and the tests: which classes exist, what
they do, how they work together and which rules the code follows. Class and method names are the
ones in the code. The design report itself (pattern discussion, trade-offs, UML diagrams, mapping
table) is written separately.

## Model and timing

- Time moves in **ticks**, in one thread. `Simulation.tick()` advances the clock, lets scheduled
  passengers press their buttons, then calls `ElevatorController.tick()`, which retries calls no
  car could take yet and calls `tick()` on every car.
- An idle car needs one tick to start, then moves one floor per tick. A stop keeps the doors open
  for 2 ticks.
- Default building (`BuildingConfig.defaults()`): 10 floors (lobby = 0), 3 cars named A, B, C,
  8 people per car, doors open for 2 ticks.
- The same input always gives the same result, so tests can check exact tick counts.

## Classes

| Package | Class | What it does |
|---------|-------|--------------|
| `core` | `Direction` | `UP`, `DOWN`, `NONE` |
| | `HallCall` | a lit hall button: floor + direction, e.g. `5^` |
| | `Passenger` | origin, destination and timing of one person; status `WAITING`, `RIDING`, `DELIVERED`, ... |
| | `BuildingConfig` | floors, cars, capacity, door time |
| | `SimulationClock` | the current tick |
| `elevator` | `Elevator` | one car: floor, passengers, stops, assigned calls; forwards its behaviour to its current state |
| | `ElevatorState` | interface of the states: `tick`, `onEnter`, `onFireAlarm`, `onAlarmCleared`, `acceptsHallCalls` |
| | `IdleState`, `MovingState`, `MovingUpState`, `MovingDownState`, `DoorsOpenState`, `EmergencyState` | the states |
| `mediator` | `ElevatorMediator` | interface: `hallCallRequested(panel, direction)`, `elevatorArrived(elevator, floor, direction, freeCapacity)` |
| | `ElevatorController` | implements it: gives each call to one car, coordinates cars and panels, fire alarm |
| | `FloorPanel` | the up/down buttons and the waiting queues of one floor |
| `strategy` | `DispatchStrategy` | interface: `selectElevator(call, candidates)` |
| | `NearestElevatorStrategy`, `LeastBusyStrategy`, `DirectionAwareStrategy` | the three algorithms |
| | `DispatchStrategies` | list of all algorithms, lookup by name |
| `observer` | `ElevatorObserver` | interface: `onElevatorEvent(event)` |
| | `ElevatorEventSource` | `addObserver`, `removeObserver` (implemented by `Elevator`) |
| | `ElevatorEvent`, `EventType` | what happened, with a snapshot of the car (floor, direction, state, load) |
| | `FloorDisplay` | one per floor, shows every car, e.g. `4^`, `HERE^`, `FIRE` |
| | `StatisticsCollector` | waiting time, journey time, floors travelled |
| `simulation` | `Simulation` | builds a building and runs the tick loop |
| | `ScenarioGenerator` | random passengers (mixed, morning rush, evening rush) from a seed |
| | `StrategyComparison` | runs the same passengers with every algorithm |
| `web` | `WebServer` | HTTP server and JSON API; one building per browser (cookie) |
| | `SimulationSession` | one building as the web page sees it |
| | `WebEventFeed` | observer that keeps the latest events for the page |
| | `Json` | small JSON writer and form parser |

Event types (`EventType`): `STATE_CHANGED`, `DIRECTION_CHANGED`, `MOVED`, `DOORS_OPENED`,
`DOORS_CLOSED`, `PASSENGER_BOARDED`, `PASSENGER_ALIGHTED`, `PASSENGER_EVACUATED`,
`HALL_CALL_ASSIGNED`, `HALL_CALL_CANCELLED`, `SNAPSHOT`.

## Where the patterns are

**State.** `Elevator` keeps its current `ElevatorState` and forwards `tick()`, `fireAlarm()` and
"can you take a call?" to it. The states change the car only through package-private methods of
`Elevator` (`changeState`, `moveOneFloor`, `openDoorsAndServe`, ...).

| State | What `tick()` does | Goes to |
|-------|--------------------|---------|
| `IdleState` | waits; when work arrives opens the doors or starts moving | `DOORS_OPEN`, `MOVING_UP`, `MOVING_DOWN` |
| `MovingUpState` / `MovingDownState` | moves one floor, stops if someone needs this floor | `DOORS_OPEN`, `IDLE`, the other direction |
| `DoorsOpenState` | lets people off and on, holds the doors for latecomers, counts down, closes | `MOVING_*`, `IDLE` |
| `EmergencyState` | goes to the lobby, evacuates, keeps the doors open, refuses calls | `IDLE` when the alarm is cleared |

**Mediator.** `ElevatorController` implements `ElevatorMediator`. `FloorPanel` and `Elevator`
only talk to the controller, never to each other.

**Strategy.** `ElevatorController` holds a `DispatchStrategy` and can swap it with
`setStrategy(...)` while the simulation runs. `StrategyComparison` uses the same interface.

**Observer.** `Elevator` implements `ElevatorEventSource` and sends an `ElevatorEvent` to every
`ElevatorObserver`. Observers: `FloorDisplay`, `StatisticsCollector`, `WebEventFeed`.

## Main flows, step by step

**1. A passenger calls a car (Mediator + Strategy).**
1. `Simulation.requestRide(5, 8)` creates a `Passenger` and calls `FloorPanel.press(passenger)`
   on floor 5.
2. If the UP button was not lit yet, the panel lights it and calls
   `controller.hallCallRequested(panel, UP)`. A lit button does not call again.
3. The controller keeps the cars that can take the call (in service, not full) and asks the
   current strategy: `strategy.selectElevator(5^, candidates)`.
4. The controller stores the choice in its `assignments` map and calls
   `elevator.assignHallCall(5^)`.
5. If no car can take the call, it goes to `pendingCalls` and is retried in the next tick.

**2. A car moves and stops (State).**
1. Every tick `Simulation` → `ElevatorController.tick()` → `elevator.tick()` →
   `state.tick(elevator)`.
2. `IdleState` sees the assigned call and changes to `MovingUpState`.
3. `MovingUpState` calls `moveOneFloor(UP)` each tick. At floor 5 it changes to
   `DoorsOpenState`.
4. `DoorsOpenState.onEnter` calls `openDoorsAndServe()`: passengers for this floor get off, then
   the car asks the controller who may board (`elevatorArrived(...)`).
5. After 2 ticks the doors close and the car picks its next state from its remaining stops.
6. On `fireAlarm()` every state changes to `EmergencyState`.

**3. The algorithm is swapped (Strategy).**
1. The page sends `POST /api/strategy name=nearest`.
2. `SimulationSession.setStrategy` finds the algorithm with `DispatchStrategies` and calls
   `controller.setStrategy(...)`.
3. Calls already given to a car keep their car; every new call uses the new algorithm.

**4. A floor display is updated (Observer).**
1. `MovingUpState` calls `elevator.moveOneFloor(UP)`.
2. `Elevator` creates `ElevatorEvent(MOVED, car A, floor 4, UP, ...)` and calls
   `onElevatorEvent` on every observer.
3. Every `FloorDisplay` sets its indicator for A to `4^`; `StatisticsCollector` adds one floor
   travelled; `WebEventFeed` adds the event to the page's activity list.
4. When the doors open, the displays get `DOORS_OPENED` and the floor where the car stands shows
   `HERE^`.

## Rules the code follows

- Every hall call is served by exactly one car. Pressing a lit button again sends nothing new.
- If another car stops on the floor first and takes the people, the controller calls off the car
  that was sent (`cancelHallCall`).
- A car never takes more people than its capacity. People left behind keep the button lit and are
  given to another car.
- A car keeps going in one direction while it has stops ahead, then turns around (LOOK).
- The doors are held open for someone who presses the button while the car is standing there.
- Ties between cars: every algorithm takes the car with the earlier letter (A before B).
- Invalid input is rejected: same origin and destination, floors outside the building, unknown
  algorithm names, buildings larger than the page can show (40 floors, 8 cars, capacity 30).
- Fire alarm: pending calls are dropped, waiting passengers are sent away, every car goes to the
  lobby and lets everyone out, and new calls are refused until the alarm is cleared.

## Decisions made during development

- **Ticks in one thread instead of one thread per car:** repeatable results, exact tests, fair
  comparison of the algorithms, no locking.
- **Web page instead of a console:** the building can be watched while it runs. The page has no
  simulation logic; it only sends actions to the API and draws the state it gets back.
- **No libraries at runtime:** the JDK's own HTTP server and a small JSON writer are enough.
- **Singleton was not used for the controller:** the comparison and the tests run many buildings
  at once, each with its own controller.

## Getting numbers for the report

The **Compare** tab runs the same passengers with all three algorithms. With 40 passengers, first
seed 1 and 50 runs it averages 50 random scenarios and shows average wait, maximum wait, journey
time and floors travelled.

## Tests

`mvn test` runs 129 JUnit 5 tests: `ElevatorStateTest`, `ElevatorControllerTest`,
`DispatchStrategyTest`, `ObserverTest`, `SimulationTest` (72 full simulations where every
passenger must arrive), `WebServerTest`, `WebEventFeedTest`, `JsonTest`.
