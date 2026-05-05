# server_all.py — avec gestion des conversations (style WhatsApp)

from fastapi import FastAPI, WebSocket, WebSocketDisconnect, HTTPException, Depends
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel
from typing import Dict, Optional
from datetime import datetime, timezone
import json

from sqlalchemy import create_engine, Column, Integer, String, ForeignKey, DateTime, Text, or_
from sqlalchemy.orm import sessionmaker, declarative_base, relationship, Session


# Configuration WAMP / MySQL

DB_DRIVER   = "mysql+pymysql"
DB_USER     = "root"
DB_PASSWORD = ""
DB_HOST     = "127.0.0.1"
DB_PORT     = "3306"
DB_NAME     = "chat_app"
HOST = "172.168.200.59"
PORT = 8000


DATABASE_URL = f"{DB_DRIVER}://{DB_USER}:{DB_PASSWORD}@{DB_HOST}:{DB_PORT}/{DB_NAME}"

engine = create_engine(DATABASE_URL, pool_pre_ping=True, pool_recycle=3600, echo=False)
SessionLocal = sessionmaker(autocommit=False, autoflush=False, bind=engine)
Base = declarative_base()


# Utilitaire : timestamp ISO toujours en UTC avec "Z"

def utc_iso(dt: datetime) -> str:
    """
    Convertit un datetime (naïf ou aware) en chaîne ISO 8601 UTC terminée par "Z".
    Garantit que le client JS interprète correctement l'heure (new Date("...Z")).
    Sans ce "Z", le navigateur traite la chaîne comme heure locale → décalage de +2h.
    """
    if dt.tzinfo is None:
        # datetime naïf stocké par SQLAlchemy sans tz → on le considère UTC
        dt = dt.replace(tzinfo=timezone.utc)
    else:
        dt = dt.astimezone(timezone.utc)
    return dt.strftime("%Y-%m-%dT%H:%M:%S.%f")[:-3] + "Z"   # millisecondes + "Z"


# Modèles SQLAlchemy


class User(Base):
    __tablename__ = "users"

    id           = Column(Integer, primary_key=True, index=True)
    username     = Column(String(100), unique=True, index=True, nullable=False)
    password     = Column(String(255), nullable=False)
    display_name = Column(String(150))
    created_at   = Column(DateTime(timezone=True), default=lambda: datetime.now(timezone.utc))


class Conversation(Base):
    """
    Une conversation entre exactement deux utilisateurs.
    user1_id < user2_id (convention pour éviter les doublons).
    """
    __tablename__ = "conversations"

    id              = Column(Integer, primary_key=True, index=True)
    user1_id        = Column(Integer, ForeignKey("users.id"), nullable=False)
    user2_id        = Column(Integer, ForeignKey("users.id"), nullable=False)
    created_at      = Column(DateTime(timezone=True), default=lambda: datetime.now(timezone.utc))
    last_message_at = Column(DateTime(timezone=True), default=lambda: datetime.now(timezone.utc))

    user1    = relationship("User", foreign_keys=[user1_id])
    user2    = relationship("User", foreign_keys=[user2_id])
    messages = relationship("Message", back_populates="conversation", order_by="Message.timestamp")


class Message(Base):
    __tablename__ = "messages"

    id              = Column(Integer, primary_key=True, index=True)
    conversation_id = Column(Integer, ForeignKey("conversations.id"), nullable=False)
    sender_id       = Column(Integer, ForeignKey("users.id"), nullable=False)
    content         = Column(Text, nullable=False)
    timestamp       = Column(DateTime(timezone=True), default=lambda: datetime.now(timezone.utc), index=True)

    conversation = relationship("Conversation", back_populates="messages")
    sender       = relationship("User", foreign_keys=[sender_id])


def init_db():
    Base.metadata.create_all(bind=engine)


# App FastAPI

app = FastAPI(title="Chat App", version="2.1.0")

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

init_db()


# Dépendance DB

def get_db():
    db = SessionLocal()
    try:
        yield db
    finally:
        db.close()


# Helpers conversation

def get_or_create_conversation(db: Session, user_a: int, user_b: int) -> Conversation:
    u1, u2 = min(user_a, user_b), max(user_a, user_b)
    conv = db.query(Conversation).filter(
        Conversation.user1_id == u1,
        Conversation.user2_id == u2,
    ).first()
    if not conv:
        conv = Conversation(user1_id=u1, user2_id=u2)
        db.add(conv)
        db.commit()
        db.refresh(conv)
    return conv


# WebSocket — connexions actives

active_connections: Dict[int, WebSocket] = {}


async def connect_ws(websocket: WebSocket, user_id: int):
    await websocket.accept()
    active_connections[user_id] = websocket


def disconnect_ws(user_id: int):
    active_connections.pop(user_id, None)


async def send_to(user_id: int, payload: dict):
    ws = active_connections.get(user_id)
    if ws:
        try:
            await ws.send_text(json.dumps(payload))
        except Exception:
            disconnect_ws(user_id)


def save_message(conversation_id: int, sender_id: int, content: str) -> Message:
    db = SessionLocal()
    try:
        msg = Message(conversation_id=conversation_id, sender_id=sender_id, content=content)
        db.add(msg)
        conv = db.query(Conversation).filter(Conversation.id == conversation_id).first()
        if conv:
            conv.last_message_at = datetime.now(timezone.utc)
        db.commit()
        db.refresh(msg)
        return msg
    finally:
        db.close()


# Schémas Pydantic

class UserCreate(BaseModel):
    username:     str
    password:     str
    display_name: Optional[str] = None


class LoginRequest(BaseModel):
    username: str
    password: str


# Routes utilisateurs

@app.post("/auth/register", summary="Inscription")
def register(user: UserCreate, db: Session = Depends(get_db)):
    if db.query(User).filter(User.username == user.username).first():
        raise HTTPException(status_code=400, detail="Nom d'utilisateur déjà utilisé")
    new_user = User(
        username=user.username,
        password=user.password,
        display_name=user.display_name or user.username,
    )
    db.add(new_user)
    db.commit()
    db.refresh(new_user)
    return {"message": "Compte créé", "user_id": new_user.id, "display_name": new_user.display_name}


@app.post("/auth/login", summary="Connexion")
def login(credentials: LoginRequest, db: Session = Depends(get_db)):
    user = db.query(User).filter(
        User.username == credentials.username,
        User.password == credentials.password,
    ).first()
    if not user:
        raise HTTPException(status_code=401, detail="Identifiant ou mot de passe incorrect")
    return {"message": "Connexion réussie", "user_id": user.id, "display_name": user.display_name}


@app.get("/users", summary="Lister tous les utilisateurs")
def list_users(db: Session = Depends(get_db)):
    users = db.query(User).all()
    return [{"id": u.id, "username": u.username, "display_name": u.display_name} for u in users]


@app.get("/users/{user_id}", summary="Profil d'un utilisateur")
def get_user(user_id: int, db: Session = Depends(get_db)):
    u = db.query(User).filter(User.id == user_id).first()
    if not u:
        raise HTTPException(status_code=404, detail="Utilisateur introuvable")
    return {"id": u.id, "username": u.username, "display_name": u.display_name}


# Routes conversations

@app.get("/conversations/{user_id}", summary="Liste des conversations d'un utilisateur")
def list_conversations(user_id: int, db: Session = Depends(get_db)):
    convs = (
        db.query(Conversation)
        .filter(or_(Conversation.user1_id == user_id, Conversation.user2_id == user_id))
        .order_by(Conversation.last_message_at.desc())
        .all()
    )
    result = []
    for c in convs:
        other = c.user2 if c.user1_id == user_id else c.user1
        last_msg = c.messages[-1] if c.messages else None
        result.append({
            "conversation_id": c.id,
            "other_user_id":   other.id,
            "other_username":  other.username,
            "other_display":   other.display_name,
            "last_message":    last_msg.content if last_msg else None,
            "last_message_at": utc_iso(c.last_message_at),
        })
    return result


@app.post("/conversations", summary="Créer ou récupérer une conversation")
def start_conversation(user_a: int, user_b: int, db: Session = Depends(get_db)):
    conv = get_or_create_conversation(db, user_a, user_b)
    return {"conversation_id": conv.id}


# Routes messages

@app.get("/messages/{conversation_id}", summary="Historique d'une conversation")
def get_messages(conversation_id: int, db: Session = Depends(get_db)):
    conv = db.query(Conversation).filter(Conversation.id == conversation_id).first()
    if not conv:
        raise HTTPException(status_code=404, detail="Conversation introuvable")
    return [
        {
            "id":             m.id,
            "sender_id":      m.sender_id,
            "sender_display": m.sender.display_name,
            "content":        m.content,
            "timestamp":      utc_iso(m.timestamp),   # ← toujours "Z"
        }
        for m in conv.messages
    ]


# ---------------------------------------------------------------------------
# WebSocket — /chat/{user_id}/{receiver_id}
# ---------------------------------------------------------------------------

@app.websocket("/chat/{user_id}/{receiver_id}")
async def websocket_endpoint(websocket: WebSocket, user_id: int, receiver_id: int):
    """
    Connexion WebSocket pour le chat temps réel.

    Protocole côté client :
      • Envoyer  : JSON { content: string, client_msg_id: string }
      • Recevoir : JSON { ...champs message..., is_echo: bool }
        - is_echo=false → nouveau message entrant d'un autre utilisateur → append
        - is_echo=true  → confirmation de son propre envoi → remplacer le message
                          optimiste identifié par client_msg_id, NE PAS append
    """
    await connect_ws(websocket, user_id)

    db = SessionLocal()
    conv = get_or_create_conversation(db, user_id, receiver_id)
    conv_id = conv.id
    db.close()

    try:
        while True:
            text = await websocket.receive_text()

            try:
                data = json.loads(text)
                content = data.get("content", "")
                client_msg_id = data.get("client_msg_id")   # ID temporaire côté client
            except Exception:
                content = text
                client_msg_id = None

            if not content:
                continue

            # Persist
            msg = save_message(conv_id, user_id, content)

            db2 = SessionLocal()
            sender = db2.query(User).filter(User.id == user_id).first()
            sender_display = sender.display_name if sender else None
            db2.close()

            base_payload = {
                "id":               msg.id,
                "conversation_id":  conv_id,
                "sender_id":        user_id,
                "sender_display":   sender_display,
                "content":          content,
                "timestamp":        utc_iso(msg.timestamp),   # ← "Z" garanti
                "client_msg_id":    client_msg_id,
            }

            # ----------------------------------------------------------------
            # Destinataire  → is_echo=False  → le client fait un append normal
            # ----------------------------------------------------------------
            await send_to(receiver_id, {**base_payload, "is_echo": False})

            # ----------------------------------------------------------------
            # Expéditeur    → is_echo=True   → le client REMPLACE son message
            #                 optimiste (via client_msg_id), sans en ajouter un.
            #
            # Pourquoi ne pas simplement ne rien envoyer à l'expéditeur ?
            # Parce que le timestamp serveur (UTC) doit remplacer l'heure locale
            # affichée provisoirement, et le msg.id serveur doit être connu
            # pour d'éventuelles suppressions / réactions futures.
            # ----------------------------------------------------------------
            await send_to(user_id, {**base_payload, "is_echo": True})

    except WebSocketDisconnect:
        disconnect_ws(user_id)


# ---------------------------------------------------------------------------
# Lancement
# ---------------------------------------------------------------------------

if __name__ == "__main__":
    import uvicorn
    uvicorn.run("server_all:app", host=HOST, port=PORT, reload=True)