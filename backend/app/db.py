# Database engine and connection setup

import os

from dotenv import load_dotenv
from sqlalchemy import create_engine, text
from sqlalchemy.pool import NullPool

load_dotenv()

USER = os.getenv("user")
PASSWORD = os.getenv("password")
HOST = os.getenv("host")
PORT = os.getenv("port")
DBNAME = os.getenv("dbname")

DATABASE_URL = f"postgresql+psycopg://{USER}:{PASSWORD}@{HOST}:{PORT}/{DBNAME}?sslmode=require"

engine = create_engine(DATABASE_URL, poolclass=NullPool)

_bind_cols = False


# device_name / bound_at columns are new, old databases may not have them yet
def has_bind_cols(conn) -> bool:
    global _bind_cols
    if not _bind_cols:
        found = conn.execute(
            text(
                "select count(*) from information_schema.columns "
                "where table_name = 'patients' and column_name in ('device_name', 'bound_at')"
            )
        ).scalar()
        _bind_cols = found == 2
    return _bind_cols
