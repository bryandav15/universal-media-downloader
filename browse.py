import sys
import os

try:
    import tkinter as tk
    from tkinter import filedialog

    root = tk.Tk()
    root.withdraw()
    root.attributes('-topmost', True)
    folder = filedialog.askdirectory(title="VANTUS UMD - Selecciona Carpeta de Destino")
    root.destroy()

    if folder:
        print(os.path.normpath(folder), flush=True)
    else:
        print("", flush=True)
except Exception:
    print("", flush=True)
