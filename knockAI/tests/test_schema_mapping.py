"""Check ORM queries against the backend's DDL, not ORM-generated tables."""
import re
import unittest
from pathlib import Path
from unittest.mock import patch

from sqlalchemy import create_engine, inspect, select


class SchemaMappingTest(unittest.TestCase):
    @patch.dict("os.environ", DATABASE_URL="sqlite:///:memory:")
    def test_mapped_columns_match_backend_schema(self):
        from app.models import Base

        root = Path(__file__).resolve().parents[2]
        ddl = (root / "knockBE/src/main/resources/db/schema.sql").read_text(encoding="utf-8")
        tables = dict(re.findall(
            r"CREATE TABLE IF NOT EXISTS (\w+) (\(.*?\n\));", ddl, re.DOTALL
        ))
        with create_engine("sqlite://").connect() as conn:
            for mapper in Base.registry.mappers:
                name = mapper.local_table.name
                with self.subTest(table=name):
                    conn.exec_driver_sql(f'CREATE TABLE "{name}" {tables[name]}')
                    expected = {c["name"] for c in inspect(conn).get_columns(name)}
                    self.assertEqual({c.name for c in mapper.columns}, expected)
                    conn.execute(select(mapper.class_).limit(1)).all()
