"""
Minimal reference server for the RFID Attendance Android app.

This is a STUB to show the contract the app expects — swap it out for
whatever your existing RC522-bridge server already uses, as long as it
accepts POST /attendance/scan with the JSON body shown below.

Run:
    pip install flask flask-cors
    python attendance_receiver.py

The app POSTs here on every tap. This stub then pushes the UID to any
connected browser tab via Server-Sent Events (SSE), so your existing
attendance webpage can listen the same way it might already listen to
the RC522 bridge over WebSocket/SSE — just point it at /events instead.
"""

from flask import Flask, request, jsonify, Response
from flask_cors import CORS
import json
import queue
import time

app = Flask(__name__)
CORS(app)

# Very simple pub/sub: one queue per connected browser tab.
subscribers = []


@app.route("/attendance/scan", methods=["POST"])
def scan():
    data = request.get_json(force=True, silent=True) or {}
    uid = data.get("uid")
    uid_formatted = data.get("uid_formatted")
    timestamp = data.get("timestamp")
    source = data.get("source", "unknown")

    if not uid:
        return jsonify({"error": "missing uid"}), 400

    print(f"[{timestamp}] Tap from {source}: {uid_formatted or uid}")

    event = {
        "uid": uid,
        "uid_formatted": uid_formatted,
        "timestamp": timestamp,
        "source": source,
    }
    for q in subscribers:
        q.put(event)

    return jsonify({"status": "ok", "uid": uid}), 200


@app.route("/events")
def events():
    def stream():
        q = queue.Queue()
        subscribers.append(q)
        try:
            while True:
                event = q.get()
                yield f"data: {json.dumps(event)}\n\n"
        finally:
            subscribers.remove(q)

    return Response(stream(), mimetype="text/event-stream")


if __name__ == "__main__":
    # 0.0.0.0 so phones on the same LAN/wifi can reach it — adjust the port
    # to match whatever your existing browser attendance page expects.
    app.run(host="0.0.0.0", port=5000)
