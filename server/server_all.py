# server_all.py — Gestion des conversations de groupe (Style WhatsApp / Discord)

from fastapi import FastAPI, WebSocket, WebSocketDisconnect, HTTPException, Depends
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel
from typing import Dict, List, Optional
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
HOST = "192.168.1.225"
PORT = 8000


DATABASE_URL = f"{DB_DRIVER}://{DB_USER}:{DB_PASSWORD}@{DB_HOST}:{DB_PORT}/{DB_NAME}"

engine = create_engine(DATABASE_URL, pool_pre_ping=True, pool_recycle=3600, echo=False)
SessionLocal = sessionmaker(autocommit=False, autoflush=False, bind=engine)
Base = declarative_base()


# Utilitaire : timestamp ISO toujours en UTC avec "Z"

def utc_iso(dt: datetime) -> str:
    """
    Convertit un datetime en chaîne ISO 8601 UTC terminée par "Z".
    Garantit que le client interprète correctement l'heure sans décalage de +2h.
    """
    if dt.tzinfo is None:
        dt = dt.replace(tzinfo=timezone.utc)
    else:
        dt = dt.astimezone(timezone.utc)
    return dt.strftime("%Y-%m-%dT%H:%M:%S.%f")[:-3] + "Z"


# Modèles SQLAlchemy

class UserConversation(Base):
    """ Table de liaison entre les Utilisateurs et les Conversations (Groupes) """
    __tablename__ = "user_conversations"

    id              = Column(Integer, primary_key=True, index=True)
    user_id         = Column(Integer, ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    conversation_id = Column(Integer, ForeignKey("conversations.id", ondelete="CASCADE"), nullable=False)
    joined_at       = Column(DateTime(timezone=True), default=lambda: datetime.now(timezone.utc))


class User(Base):
    __tablename__ = "users"

    id           = Column(Integer, primary_key=True, index=True)
    username     = Column(String(100), unique=True, index=True, nullable=False)
    password     = Column(String(255), nullable=False)
    display_name = Column(String(150))
    created_at   = Column(DateTime(timezone=True), default=lambda: datetime.now(timezone.utc))


class Conversation(Base):
    """
    Une conversation représente un groupe / salon contenant plusieurs utilisateurs.
    """
    __tablename__ = "conversations"

    id              = Column(Integer, primary_key=True, index=True)
    name            = Column(String(150), nullable=False)
    description     = Column(String(255), nullable=True)
    created_by      = Column(Integer, ForeignKey("users.id"), nullable=False)
    created_at      = Column(DateTime(timezone=True), default=lambda: datetime.now(timezone.utc))
    last_message_at = Column(DateTime(timezone=True), default=lambda: datetime.now(timezone.utc))

    creator  = relationship("User", foreign_keys=[created_by])
    messages = relationship("Message", back_populates="conversation", order_by="Message.timestamp", cascade="all, delete-orphan")


class Message(Base):
    __tablename__ = "messages"

    id              = Column(Integer, primary_key=True, index=True)
    conversation_id = Column(Integer, ForeignKey("conversations.id", ondelete="CASCADE"), nullable=False)
    sender_id       = Column(Integer, ForeignKey("users.id"), nullable=False)
    content         = Column(Text, nullable=False)
    timestamp       = Column(DateTime(timezone=True), default=lambda: datetime.now(timezone.utc), index=True)

    conversation = relationship("Conversation", back_populates="messages")
    sender       = relationship("User", foreign_keys=[sender_id])


def init_db():
    Base.metadata.create_all(bind=engine)


# App FastAPI

app = FastAPI(title="Chat App - Group Edition", version="3.1.0")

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


# WebSocket — Stockage des connexions par conversation_id
# Structure: { conversation_id: { user_id: WebSocket } }
active_connections: Dict[int, Dict[int, WebSocket]] = {}


async def connect_ws(websocket: WebSocket, conversation_id: int, user_id: int):
    await websocket.accept()
    if conversation_id not in active_connections:
        active_connections[conversation_id] = {}
    active_connections[conversation_id][user_id] = websocket


def disconnect_ws(conversation_id: int, user_id: int):
    if conversation_id in active_connections:
        active_connections[conversation_id].pop(user_id, None)
        if not active_connections[conversation_id]:
            active_connections.pop(conversation_id, None)


async def broadcast_to_conversation(conversation_id: int, sender_id: int, base_payload: dict):
    """
    Diffuse le message à tous les membres connectés à cette conversation spécifique.
    Calcule dynamiquement le champ 'is_echo'.
    """
    if conversation_id in active_connections:
        targets = list(active_connections[conversation_id].items())
        for user_id, ws in targets:
            payload = {**base_payload, "is_echo": (user_id == sender_id)}
            try:
                await ws.send_text(json.dumps(payload))
            except Exception:
                disconnect_ws(conversation_id, user_id)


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


class UserUpdate(BaseModel):
    display_name: Optional[str] = None
    password: Optional[str] = None


class LoginRequest(BaseModel):
    username: str
    password: str


class ConversationCreate(BaseModel):
    name:        str
    description: Optional[str] = ""
    created_by:  int


class AddUserRequest(BaseModel):
    user_id: int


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


@app.put("/users/{user_id}", summary="Mettre à jour le profil")
def update_profile(user_id: int, request: UserUpdate, db: Session = Depends(get_db)):
    # 1. Chercher l'utilisateur dans la base de données
    user = db.query(User).filter(User.id == user_id).first()
    
    if not user:
        raise HTTPException(status_code=404, detail="Utilisateur introuvable")
    
    # 2. Mettre à jour les champs s'ils sont fournis
    if request.display_name:
        user.display_name = request.display_name
        
    if request.password:
        # Note : Dans une vraie app, on devrait hacher le mot de passe ici
        user.password = request.password
        
    # 3. Sauvegarder les changements
    try:
        db.commit()
        db.refresh(user)
        return {
            "user_id": user.id, 
            "display_name": user.display_name,
            "message": "Profil mis à jour avec succès"
        }
    except Exception as e:
        db.rollback()
        raise HTTPException(status_code=500, detail="Erreur lors de la mise à jour")


# Routes conversations (Groupes)

@app.get("/conversations/{user_id}", summary="Liste des conversations d'un utilisateur")
def list_conversations(user_id: int, db: Session = Depends(get_db)):
    convs = (
        db.query(Conversation)
        .join(UserConversation, UserConversation.conversation_id == Conversation.id)
        .filter(UserConversation.user_id == user_id)
        .order_by(Conversation.last_message_at.desc())
        .all()
    )
    
    result = []
    for c in convs:
        last_msg = c.messages[-1] if c.messages else None
        result.append({
            "conversation_id": c.id,
            "name":            c.name,
            "description":     c.description,
            "created_by":      c.created_by,
            "last_message":    last_msg.content if last_msg else None,
            "last_message_at": utc_iso(c.last_message_at),
        })
    return result


@app.post("/conversations", summary="Créer une conversation de groupe")
def create_conversation(payload: ConversationCreate, db: Session = Depends(get_db)):
    creator = db.query(User).filter(User.id == payload.created_by).first()
    if not creator:
        raise HTTPException(status_code=404, detail="Créateur introuvable")
        
    new_conv = Conversation(
        name=payload.name,
        description=payload.description,
        created_by=payload.created_by
    )
    db.add(new_conv)
    db.commit()
    db.refresh(new_conv)

    membership = UserConversation(user_id=payload.created_by, conversation_id=new_conv.id)
    db.add(membership)
    db.commit()

    return {
        "conversation_id": new_conv.id,
        "name":            new_conv.name,
        "description":     new_conv.description,
        "created_by":      new_conv.created_by,
        "last_message":    None,
        "last_message_at": utc_iso(new_conv.last_message_at)
    }


@app.post("/conversations/{conversation_id}/users", summary="Inviter / Ajouter un membre au groupe")
def add_user_to_conversation(conversation_id: int, payload: AddUserRequest, db: Session = Depends(get_db)):
    conv = db.query(Conversation).filter(Conversation.id == conversation_id).first()
    if not conv:
        raise HTTPException(status_code=404, detail="Conversation introuvable")

    user = db.query(User).filter(User.id == payload.user_id).first()
    if not user:
        raise HTTPException(status_code=404, detail="Utilisateur introuvable")

    already_in = db.query(UserConversation).filter(
        UserConversation.conversation_id == conversation_id,
        UserConversation.user_id == payload.user_id
    ).first()
    
    if already_in:
        return {"message": "L'utilisateur est déjà membre de cette conversation"}

    new_membership = UserConversation(user_id=payload.user_id, conversation_id=conversation_id)
    db.add(new_membership)
    db.commit()

    return {"message": f"Utilisateur {user.display_name} ajouté avec succès au groupe"}


# Routes messages

@app.get("/messages/{conversation_id}", summary="Historique d'une conversation de groupe")
def get_messages(conversation_id: int, db: Session = Depends(get_db)):
    conv = db.query(Conversation).filter(Conversation.id == conversation_id).first()
    if not conv:
        raise HTTPException(status_code=404, detail="Conversation introuvable")
    return [
        {
            "id":              m.id,
            "conversation_id": conversation_id,
            "sender_id":       m.sender_id,
            "sender_display":  m.sender.display_name if m.sender else "Inconnu",
            "content":         m.content,
            "timestamp":       utc_iso(m.timestamp),
        }
        for m in conv.messages
    ]


# ---------------------------------------------------------------------------
# WebSocket — /ws/chat/{conversation_id}/{user_id}
# ---------------------------------------------------------------------------

@app.websocket("/ws/chat/{conversation_id}/{user_id}")
async def websocket_endpoint(websocket: WebSocket, conversation_id: int, user_id: int):
    """
    Connexion WebSocket pour le chat de groupe en temps réel.
    """
    await connect_ws(websocket, conversation_id, user_id)

    try:
        while True:
            text = await websocket.receive_text()

            try:
                data = json.loads(text)
                content = data.get("content", "")
                client_msg_id = data.get("client_msg_id")
            except Exception:
                content = text
                client_msg_id = None

            if not content:
                continue

            # Enregistrement en BDD
            msg = save_message(conversation_id, user_id, content)

            # Récupération des informations de l'expéditeur
            db2 = SessionLocal()
            sender = db2.query(User).filter(User.id == user_id).first()
            sender_display = sender.display_name if sender else "Inconnu"
            db2.close()

            # Préparation du payload de réponse unifié
            base_payload = {
                "id":              msg.id,
                "conversation_id": conversation_id,
                "sender_id":       user_id,
                "sender_display":  sender_display,
                "content":         content,
                "timestamp":       utc_iso(msg.timestamp),
                "client_msg_id":   client_msg_id,
            }

            # Diffusion (Broadcast) à tous les membres connectés à cette conversation
            await broadcast_to_conversation(conversation_id, sender_id=user_id, base_payload=base_payload)

    except WebSocketDisconnect:
        disconnect_ws(conversation_id, user_id)


# ---------------------------------------------------------------------------
# Lancement
# ---------------------------------------------------------------------------

if __name__ == "__main__":
    import uvicorn
    uvicorn.run("server_all:app", host=HOST, port=PORT, reload=True)