VALORANT Game Monitor

A desktop application for monitoring PC performance and hardware statistics while gaming.

VALORANT Game Monitor is a Java Swing application with a modern dark-themed interface that displays real-time system telemetry, GPU information, FPS, and Frame Time.

Features

System Monitoring

- CPU usage
- RAM usage
- GPU usage
- GPU temperature
- GPU Hot Spot temperature
- GPU memory temperature
- GPU power consumption
- GPU core clock
- GPU memory clock
- VRAM usage and total capacity
- GPU fan speed

Gaming Statistics

- Real-time FPS monitoring
- Frame Time monitoring
- Automatic VALORANT process detection
- Game status display:
  - Waiting for game
  - Game detected / monitoring

FPS and Frame Time are collected using PresentMon.

Interface

- Modern dark-themed interface with red accents
- Live performance statistics
- Customizable dashboard
- Settings page for showing or hiding individual metrics
- Automatic rearrangement of metric cards when settings are applied

Requirements

- Windows 10 or Windows 11
- Java JDK installed

Installation and Launch

You don't need to manually configure or launch LibreHardwareMonitor.

The application starts the required monitoring processes automatically and closes them when the application exits.

Step 1 — Download the repository

Download this repository using the Code → Download ZIP button on GitHub, then extract the archive.

Step 2 — Build the application

Open the extracted project folder and run:

"Build.bat"

This script compiles "Main.java" and generates the required ".class" files.

Wait until compilation finishes.

Step 3 — Launch

After successful compilation, run:

"StartMonitor.bat"

The application will start and the monitoring interface will appear.

That's it! The application is ready to use.

Project Structure

MonitoringKlient/
│
├── Main.java          # Main application source code
├── Build.bat          # Compilation script
├── StartMonitor.bat   # Application launch script
├── .gitignore
└── .gitattributes

Technologies Used

- Java — application logic
- Java Swing — graphical user interface
- LibreHardwareMonitor — hardware sensor monitoring
- PresentMon — FPS and Frame Time tracking
- PowerShell — system information collection

Notes

- Hardware sensor availability depends on the device and LibreHardwareMonitor support.
- LibreHardwareMonitor is launched automatically by the application.
- Monitoring processes are terminated when the application is closed.
- FPS and Frame Time monitoring are designed for VALORANT.
- The application is currently configured to detect "VALORANT-Win64-Shipping.exe".

Author

SkoRoy58

GitHub: "@SkoRoy58" (https://github.com/SkoRoy58)

---

VALORANT Game Monitor — real-time PC performance monitoring in a clean and simple interface.
