# server/websocket.py
from typing import Dict
from fastapi import WebSocket
from server.bdd import SessionLocal
from server.models import Message

# Dictionnaire des connexions actives : user_id -> WebSocket
active_connections: Dict[int, WebSocket] = {}

async def connect(websocket: WebSocket, user_id: int):
    await websocket.accept()
    active_connections[user_id] = websocket

def disconnect(user_id: int):
    if user_id in active_connections:
        del active_connections[user_id]

async def send_personal_message(user_id: int, message: str):
    if user_id in active_connections:
        try:
            await active_connections[user_id].send_text(message)
        except:
            disconnect(user_id)

def save_message(sender_id: int, receiver_id: int, content: str):
    db = SessionLocal()
    msg = Message(sender_id=sender_id, receiver_id=receiver_id, content=content)
    db.add(msg)
    db.commit()
    db.close()