# Canteen Rush

A campus canteen order and kitchen simulator built in **Java Swing**.

## Features

- **Menu & Inventory**: Browse items with live stock counts; sold-out items are automatically blocked from selection and ordering.
- **Cart & Customization**: Add items with optional *Extra cheese (+AED 3)* and *Large size (+AED 4)* modifiers, calculate live totals, and generate a formatted order receipt.
- **Concurrent Kitchen Simulation**: Three background cook threads (`Cook 1`, `Cook 2`, `Cook 3`) pick up orders FIFO from a shared queue, prepare them according to the longest item prep time, and move them across the live **Order Board** (`Placed` → `Preparing` → `Ready`) and **Order History**.
- **Rush Hour Mode**: Simulates a burst of 10 random customer orders to test concurrency and stock synchronization.

## Requirements

- **JDK 16+** (uses `Stream.toList()` and switch expressions).

## How to Run

Run directly as a single-file Java source program:

```bash
java CanteenRush.java
```

Or compile and run:

```bash
javac CanteenRush.java
java CanteenRush
```

## Object-Oriented Programming Concepts Used

- **Classes, Objects & Encapsulation**: Nested domain models (`MenuItem`, `Line`, `Order`, `Status`) with `final` immutable fields, accessors (`price()`, `total()`, `prepSeconds()`), and `private` UI/state encapsulation.
- **Inheritance & Polymorphism**: `CanteenRush extends JFrame`; `Line` overrides `Object.toString()`.
- **Multithreading & Synchronization**: Three daemon worker threads (`Thread`, `Thread.sleep`), `synchronized (menu)` blocks protecting stock updates, `BlockingQueue` (`LinkedBlockingQueue`) for FIFO producer–consumer order dispatch, `CopyOnWriteArrayList`, `AtomicInteger`, `volatile`, and `SwingUtilities.invokeLater` for thread-safe EDT updates.
- **Exception Handling**: `try-catch` handling of `InterruptedException` in cook threads.
- **Delegation Event Model & Design Patterns**:
  - **Observer**: Swing listeners (`ActionListener`, `ListSelectionListener`, `ChangeListener`) and `DefaultListModel` updates.
  - **Composite**: Nested `JPanel` containers composing the 3-column UI.
  - **Strategy**: Interchangeable layout managers (`BorderLayout`, `GridLayout`, `BoxLayout`) and custom `ListCellRenderer`s.
  - **Decorator**: `JScrollPane` adding scrollbars to lists/text areas and `CompoundBorder` layering borders.
