# Python WebSocket Implementation

This reference contains generic Python examples. NEXORA runs on Cloudflare Workers; these Python examples are reference patterns only and are not directly deployable in the NEXORA backend.

## aiohttp WebSocket Server

```python
from aiohttp import web, WSMsgType
import asyncio
import json

# NOTE: verify_token() is application-specific and must be implemented.
class WebSocketManager:
    def __init__(self):
        self.connections = {}  # user_id -> websocket
        self.rooms = {}        # room_id -> set of user_ids

    async def connect(self, user_id, ws):
        self.connections[user_id] = ws

    async def disconnect(self, user_id):
        self.connections.pop(user_id, None)
        for members in self.rooms.values():
            members.discard(user_id)

    async def join_room(self, user_id, room_id):
        self.rooms.setdefault(room_id, set()).add(user_id)

    async def broadcast_to_room(self, room_id, message, exclude=None):
        for user_id in self.rooms.get(room_id, set()):
            if user_id != exclude and user_id in self.connections:
                await self.connections[user_id].send_json(message)

manager = WebSocketManager()

async def websocket_handler(request):
    ws = web.WebSocketResponse()
    await ws.prepare(request)

    token = request.query.get('token')
    user_id = verify_token(token)
    if not user_id:
        await ws.close(code=4001, message=b'Unauthorized')
        return ws

    await manager.connect(user_id, ws)
    try:
        async for msg in ws:
            if msg.type == WSMsgType.TEXT:
                data = json.loads(msg.data)
                # Validate message schema and authorize room membership
                # before processing any client request.
                if data.get('type') == 'join':
                    await manager.join_room(user_id, data['roomId'])
                elif data.get('type') == 'message':
                    await manager.broadcast_to_room(
                        data['roomId'],
                        {'type': 'message', 'userId': user_id,
                         'content': data['content']},
                        exclude=user_id
                    )
    finally:
        await manager.disconnect(user_id)
    return ws

app = web.Application()
app.router.add_get('/ws', websocket_handler)
```

## FastAPI WebSocket

```python
from fastapi import FastAPI, WebSocket, WebSocketDisconnect
from typing import Dict, Set

app = FastAPI()

class ConnectionManager:
    def __init__(self):
        self.active_connections: Dict[str, WebSocket] = {}
        self.rooms: Dict[str, Set[str]] = {}

    async def connect(self, websocket: WebSocket, user_id: str):
        await websocket.accept()
        self.active_connections[user_id] = websocket

    def disconnect(self, user_id: str):
        self.active_connections.pop(user_id, None)

    async def send_personal(self, message: dict, user_id: str):
        if user_id in self.active_connections:
            await self.active_connections[user_id].send_json(message)

    async def broadcast_room(self, room_id: str, message: dict):
        for user_id in self.rooms.get(room_id, set()):
            await self.send_personal(message, user_id)

manager = ConnectionManager()

@app.websocket('/ws/{user_id}')
async def websocket_endpoint(websocket: WebSocket, user_id: str):
    # Production code must authenticate the connection and derive user_id
    # from the verified identity; never trust this path parameter by itself.
    await manager.connect(websocket, user_id)
    try:
        while True:
            data = await websocket.receive_json()
            if data.get('action') == 'join_room':
                manager.rooms.setdefault(data['room_id'], set()).add(user_id)
            elif data.get('action') == 'message':
                await manager.broadcast_room(data['room_id'], {
                    'type': 'message', 'user_id': user_id,
                    'content': data['content']
                })
    except WebSocketDisconnect:
        manager.disconnect(user_id)
```

## Redis Pub/Sub for Scaling

Use Redis only when the deployed architecture actually requires cross-instance pub/sub and the project owner approves the additional service. For NEXORA, first evaluate Cloudflare Durable Objects and the existing platform capabilities.

```python
import redis.asyncio as redis
import asyncio
import json
import logging

logger = logging.getLogger(__name__)

class RedisPubSubManager:
    def __init__(self, redis_url: str):
        self.redis_url = redis_url
        self.redis = None
        self._listener_tasks = []

    async def connect(self):
        self.redis = await redis.from_url(
            self.redis_url, encoding='utf-8', decode_responses=True
        )
        await self.redis.ping()

    async def disconnect(self):
        for task in self._listener_tasks:
            if not task.done():
                task.cancel()
                try:
                    await task
                except asyncio.CancelledError:
                    pass
        if self.redis:
            await self.redis.aclose()

    async def publish(self, channel: str, message: dict):
        if not self.redis:
            raise RuntimeError('Not connected')
        await self.redis.publish(channel, json.dumps(message))
```

## Heartbeat

Use platform-supported ping/pong and connection lifecycle mechanisms. Avoid application-level heartbeat loops unless required by the runtime and tested.

```python
import asyncio

async def heartbeat(websocket, interval=30):
    try:
        while True:
            await asyncio.sleep(interval)
            await websocket.send_json({'type': 'ping'})
    except asyncio.CancelledError:
        raise
```
