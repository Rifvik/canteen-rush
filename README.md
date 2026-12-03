# Canteen Rush — Campus Canteen Order & Kitchen Simulator

A modular, multithreaded desktop application built in **Java Swing** for **CSF213 / ECOM F213 / MAC F212 (Object Oriented Programming)**.

## Features

- **Categorized & Sorted Menu**: Supports `FoodItem`, `BeverageItem`, and `DessertItem` subclasses sorted via `Comparable<MenuItem>`, with live inventory counts and prep-station notes.
- **Dynamic Order Customization (Decorator Pattern)**: Wrap any menu item dynamically with `ExtraCheeseDecorator (+AED 3.00)` and/or `LargeSizeDecorator (+AED 4.00)`.
- **Multithreaded Kitchen Pipeline**: Three concurrent daemon cook threads (`Cook 1`, `Cook 2`, `Cook 3`) process orders FIFO from a shared `BlockingQueue<Order>`, transitioning orders through `PLACED -> PREPARING -> READY`.
- **Rush Hour & Restock Controls**: Simulate a 10-order campus rush burst to demonstrate thread synchronization, and reset stock levels with one click.
- **Persistent File Storage**:
  - Completed orders are appended to `data/order_history.csv` and reloaded automatically on restart.
  - Current inventory counts are saved/restored via `data/inventory.csv`.
  - Individual formatted customer receipts are exported to `data/receipts/receipt_<id>.txt`.
- **Custom Exception Handling**: Domain-specific checked exceptions (`CanteenException`, `OutOfStockException`, `InvalidOrderException`) enforce order preconditions and inventory invariants.

## Project Structure

```text
src/canteen/
├── exception/
│   ├── CanteenException.java        # Base checked domain exception
│   ├── InvalidOrderException.java   # Validation precondition violation
│   └── OutOfStockException.java     # Inventory invariant violation
├── model/
│   ├── Preparable.java              # Interface for kitchen items
│   ├── MenuItem.java                # Abstract base class (Preparable, Comparable)
│   ├── FoodItem.java                # Concrete subclass (Food)
│   ├── BeverageItem.java            # Concrete subclass (Beverage)
│   ├── DessertItem.java             # Concrete subclass (Dessert)
│   ├── Orderable.java               # Decorator Component interface
│   ├── BaseOrderLine.java           # Decorator Concrete Component
│   ├── AddOnDecorator.java          # Abstract Decorator
│   ├── ExtraCheeseDecorator.java    # Concrete Decorator (+AED 3.00)
│   ├── LargeSizeDecorator.java      # Concrete Decorator (+AED 4.00)
│   ├── OrderStatus.java             # Enum state machine (PLACED/PREPARING/READY)
│   └── Order.java                   # Order aggregate with defensive list copy
├── service/
│   ├── OrderListener.java           # Custom Observer interface
│   ├── FileStorageManager.java      # CSV & receipt File I/O persistence
│   └── KitchenManager.java          # Thread pool, BlockingQueue, stock sync, Subject
└── ui/
    ├── CanteenRushFrame.java        # Swing JFrame UI (Observer, Composite, Strategy, Decorator)
    └── CanteenRushApp.java          # Desktop Swing entry point
└── web/
    └── CanteenWebServer.java        # 100% Pure Java HTTP web server (zero JS, Vercel container)
```

## Requirements

- **JDK 17+** (tested on JDK 21)

## How to Compile & Run (Desktop Swing GUI)

```bash
javac -d out src/canteen/exception/*.java src/canteen/model/*.java src/canteen/service/*.java src/canteen/ui/*.java src/canteen/web/*.java
java -cp out canteen.ui.CanteenRushApp
```

## How to Run (Pure-Java Web Mode / Vercel Container)

```bash
PORT=8080 java -cp out canteen.web.CanteenWebServer
```

Deployed to Vercel as an OCI container via `Dockerfile.vercel` (100% Java, zero JavaScript).

On Windows PowerShell:

```powershell
$files = Get-ChildItem -Recurse -Filter *.java src | ForEach-Object { $_.FullName }
javac -d out $files
java -cp out canteen.ui.CanteenRushApp
```
