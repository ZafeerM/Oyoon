from app.config import Settings


def test_render_database_urls_get_the_psycopg_driver():
    for given in ("postgres://u:p@host:5432/db", "postgresql://u:p@host:5432/db"):
        assert Settings(database_url=given).database_url == "postgresql+psycopg://u:p@host:5432/db"


def test_other_database_urls_are_kept():
    for given in ("postgresql+psycopg://u:p@host/db", "sqlite:///./dev.db"):
        assert Settings(database_url=given).database_url == given
