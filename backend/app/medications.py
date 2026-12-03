# meds schedule - caregiver manages it, patient marks taken or skipped

from datetime import date as DateType
import re
from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException, Query
from pydantic import BaseModel
from sqlalchemy import text

from app.security import current_patient, current_user
from app.db import engine

router = APIRouter()

# owner or anyone the patient was shared with
ACCESS_SQL = (
    "select 1 from patients p "
    "left join shared_patients s on s.patient_id = p.id and s.caregiver_id = :me and s.revoked_at is null "
    "where p.id = :pid and (p.created_by = :me or s.caregiver_id = :me)"
)

# only the owner gets to change things
OWNER_SQL = "select 1 from patients where id = :pid and created_by = :me"


class MedicationIn(BaseModel):
    name: str
    dosage: str | None = None
    time: str | None = None


class LogIn(BaseModel):
    status: str
    date: DateType | None = None
    current_time: str | None = None


def _upsert_medication_log(
    conn,
    medication_id: UUID,
    status: str,
    log_date: DateType | None = None,
):
    if status not in ("taken", "skipped"):
        raise HTTPException(400, "status must be taken or skipped")

    date_sql = "cast(:log_date as date)" if log_date is not None else "current_date"
    params: dict = {"mid": medication_id, "status": status}
    if log_date is not None:
        params["log_date"] = log_date

    existing = conn.execute(
        text(
            f"select status from medications_logs "
            f"where medication_id = :mid and date = {date_sql}"
        ),
        params,
    ).first()

    # Tidak boleh untaken / unskip (memencet hal yang sama)
    if existing and existing[0] == status:
        raise HTTPException(400, f"already marked as {status}")

    if existing:
        conn.execute(
            text(
                f"update medications_logs set status = :status "
                f"where medication_id = :mid and date = {date_sql}"
            ),
            params,
        )
    else:
        conn.execute(
            text(
                f"insert into medications_logs (medication_id, status, date) "
                f"values (:mid, :status, {date_sql}) "
                "on conflict (medication_id, date) do update set status = excluded.status"
            ),
            params,
        )


@router.get("/patients/{patient_id}/medications")
def list_medications(
    patient_id: UUID,
    log_date: DateType | None = Query(default=None),
    me: UUID = Depends(current_user),
):
    date_sql = "cast(:log_date as date)" if log_date is not None else "current_date"
    params: dict = {"pid": patient_id}
    if log_date is not None:
        params["log_date"] = log_date

    with engine.connect() as conn:
        access = conn.execute(text(ACCESS_SQL), {"pid": patient_id, "me": me}).first()
        if not access:
            raise HTTPException(404, "patient not found")

        rows = conn.execute(
            text(
                "select m.id, m.name, m.dosage, m.time, l.status "
                "from medications m "
                "left join medications_logs l "
                f"on l.medication_id = m.id and l.date = {date_sql} "
                "where m.patient_id = :pid order by m.time"
            ),
            params,
        ).fetchall()

    return [
        {
            "id": str(r[0]),
            "name": r[1],
            "dosage": r[2],
            "time": str(r[3]) if r[3] else None,
            "status_today": r[4],
        }
        for r in rows
    ]


@router.post("/patients/{patient_id}/medications", status_code=201)
def add_medication(patient_id: UUID, data: MedicationIn, me: UUID = Depends(current_user)):
    name = data.name.strip()
    if not name:
        raise HTTPException(400, "name is required")

    # time comes in as "08:00"
    if data.time and not re.match(r"^\d{1,2}:\d{2}$", data.time):
        raise HTTPException(400, "time must look like HH:MM")

    with engine.connect() as conn:
        access = conn.execute(text(ACCESS_SQL), {"pid": patient_id, "me": me}).first()
        if not access:
            raise HTTPException(404, "patient not found")

        row = conn.execute(
            text(
                "insert into medications (patient_id, name, dosage, time, created_by) "
                "values (:pid, :name, :dosage, :time, :me) returning id"
            ),
            {
                "pid": patient_id,
                "name": name,
                "dosage": data.dosage,
                "time": data.time,
                "me": me,
            },
        ).first()
        conn.commit()

    return {"id": str(row[0]), "name": name, "dosage": data.dosage, "time": data.time}


# same rule but starting from the med, not the patient
MED_ACCESS_SQL = (
    "select 1 from medications m "
    "join patients p on p.id = m.patient_id "
    "left join shared_patients s "
    "on s.patient_id = p.id and s.caregiver_id = :me and s.revoked_at is null "
    "where m.id = :mid and (p.created_by = :me or s.caregiver_id = :me)"
)


@router.put("/medications/{medication_id}")
def update_medication(medication_id: UUID, data: MedicationIn, me: UUID = Depends(current_user)):
    name = data.name.strip()
    if not name:
        raise HTTPException(400, "name is required")

    if data.time and not re.match(r"^\d{1,2}:\d{2}$", data.time):
        raise HTTPException(400, "time must look like HH:MM")

    with engine.connect() as conn:
        access = conn.execute(text(MED_ACCESS_SQL), {"mid": medication_id, "me": me}).first()
        if not access:
            raise HTTPException(404, "medication not found")

        # logs stay, only the schedule itself changes
        conn.execute(
            text(
                "update medications set name = :name, dosage = :dosage, time = :time "
                "where id = :mid"
            ),
            {"mid": medication_id, "name": name, "dosage": data.dosage, "time": data.time},
        )
        conn.commit()

    return {"id": str(medication_id), "name": name, "dosage": data.dosage, "time": data.time}


@router.delete("/medications/{medication_id}")
def delete_medication(medication_id: UUID, me: UUID = Depends(current_user)):
    with engine.connect() as conn:
        access = conn.execute(
            text(
                "select 1 from medications m "
                "join patients p on p.id = m.patient_id "
                "left join shared_patients s "
                "on s.patient_id = p.id and s.caregiver_id = :me and s.revoked_at is null "
                "where m.id = :mid and (p.created_by = :me or s.caregiver_id = :me)"
            ),
            {"mid": medication_id, "me": me},
        ).first()
        if not access:
            raise HTTPException(404, "medication not found")

        # logs point at the med, clear them first
        conn.execute(
            text("delete from medications_logs where medication_id = :mid"),
            {"mid": medication_id},
        )
        conn.execute(
            text("delete from medications where id = :mid"),
            {"mid": medication_id},
        )
        conn.commit()

    return {"status": "deleted"}


@router.post("/patients/{patient_id}/medications/{medication_id}/log")
def caregiver_log_medication(
    patient_id: UUID,
    medication_id: UUID,
    data: LogIn,
    me: UUID = Depends(current_user),
):
    with engine.connect() as conn:
        access = conn.execute(text(ACCESS_SQL), {"pid": patient_id, "me": me}).first()
        if not access:
            raise HTTPException(404, "patient not found")

        exists = conn.execute(
            text("select 1 from medications where id = :mid and patient_id = :pid"),
            {"mid": medication_id, "pid": patient_id},
        ).first()
        if not exists:
            raise HTTPException(404, "medication not found")

        _upsert_medication_log(conn, medication_id, data.status, data.date)
        conn.commit()

    return {"medication_id": str(medication_id), "status": data.status}


@router.get("/patient/medications")
def my_medications(
    log_date: DateType | None = Query(default=None),
    patient_id: UUID = Depends(current_patient),
):
    date_sql = "cast(:log_date as date)" if log_date is not None else "current_date"
    params: dict = {"pid": patient_id}
    if log_date is not None:
        params["log_date"] = log_date

    with engine.connect() as conn:
        rows = conn.execute(
            text(
                "select m.id, m.name, m.dosage, m.time, l.status "
                "from medications m "
                "left join medications_logs l "
                f"on l.medication_id = m.id and l.date = {date_sql} "
                "where m.patient_id = :pid order by m.time"
            ),
            params,
        ).fetchall()

    return [
        {
            "id": str(r[0]),
            "name": r[1],
            "dosage": r[2],
            "time": str(r[3]) if r[3] else None,
            "status_today": r[4],
        }
        for r in rows
    ]


@router.post("/medications/{medication_id}/log")
def log_medication(
    medication_id: UUID,
    data: LogIn,
    patient_id: UUID = Depends(current_patient),
):
    with engine.connect() as conn:
        mine = conn.execute(
            text("select 1 from medications where id = :mid and patient_id = :pid"),
            {"mid": medication_id, "pid": patient_id},
        ).first()
        if not mine:
            raise HTTPException(404, "medication not found")

        _upsert_medication_log(conn, medication_id, data.status, data.date)
        conn.commit()

    return {"medication_id": str(medication_id), "status": data.status}