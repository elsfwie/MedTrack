# Caregiver tools for patients, sharing, and generating codes

import hashlib
import secrets
from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel
from sqlalchemy import text

from app.security import current_user
from app.db import engine, has_bind_cols

router = APIRouter()

# Validation
class PatientIn(BaseModel):
    name: str
    age: int
    emergency_contact: str | None = None
    gender: str = "Not specified"
    medical_notes: str = ""
    emergency_contact_name: str | None = None


class ShareIn(BaseModel):
    caregiver_id: UUID

# Lists patients (logged in). Fetches all patients can or have access.
@router.get("/patients")
def list_patients(me: UUID = Depends(current_user)):
    with engine.connect() as conn:
        rows = conn.execute(
            text(
                "select p.id, p.name, p.age, p.emergency_contact, c.name, "
                "p.gender, p.medical_notes, p.emergency_contact_name "
                "from patients p "
                "left join shared_patients s "
                "on s.patient_id = p.id and s.caregiver_id = :me and s.revoked_at is null "
                "left join caregivers c on c.id = s.shared_by "
                "where p.created_by = :me or s.caregiver_id = :me "
                "order by p.created_at"
            ),
            {"me": me},
        ).fetchall()

    return [
        {
            "id": str(r[0]),
            "name": r[1],
            "age": r[2],
            "emergency_contact": r[3],
            "shared_by": r[4],
            "gender": r[5],
            "medical_notes": r[6],
            "emergency_contact_name": r[7],
        }
        for r in rows
    ]

# Single patient (logged in). Owner or shared caregiver.
@router.get("/patients/{patient_id}")
def get_patient(patient_id: UUID, me: UUID = Depends(current_user)):
    with engine.connect() as conn:
        row = conn.execute(
            text(
                "select p.id, p.name, p.age, p.emergency_contact, p.gender, "
                "p.medical_notes, p.emergency_contact_name "
                "from patients p "
                "left join shared_patients s "
                "on s.patient_id = p.id and s.caregiver_id = :me and s.revoked_at is null "
                "where p.id = :id and (p.created_by = :me or s.caregiver_id = :me)"
            ),
            {"id": patient_id, "me": me},
        ).first()

    if not row:
        raise HTTPException(404, "patient not found")

    return {
        "id": str(row[0]),
        "name": row[1],
        "age": row[2],
        "emergency_contact": row[3],
        "gender": row[4],
        "medical_notes": row[5],
        "emergency_contact_name": row[6],
    }

# Add patients (logged in). Creates new patient in the database.
@router.post("/patients", status_code=201)
def add_patient(data: PatientIn, me: UUID = Depends(current_user)):
    name = data.name.strip()
    if not name or data.age < 0:
        raise HTTPException(400, "name and age are required")

    with engine.connect() as conn:
        row = conn.execute(
            text(
                "insert into patients (name, age, emergency_contact, created_by, "
                "gender, medical_notes, emergency_contact_name) "
                "values (:name, :age, :emergency_contact, :me, "
                ":gender, :medical_notes, :emergency_contact_name) returning id"
            ),
            {
                "name": name,
                "age": data.age,
                "emergency_contact": data.emergency_contact,
                "me": me,
                "gender": data.gender,
                "medical_notes": data.medical_notes,
                "emergency_contact_name": data.emergency_contact_name,
            },
        ).first()
        conn.commit()

    return {
        "id": str(row[0]),
        "name": name,
        "age": data.age,
        "emergency_contact": data.emergency_contact,
    }

# Edit patients (logged in). Updates a patient's profile. Owner or shared caregiver with active access.
@router.put("/patients/{patient_id}")
def edit_patient(patient_id: UUID, data: PatientIn, me: UUID = Depends(current_user)):
    name = data.name.strip()
    if not name or data.age < 0:
        raise HTTPException(400, "name and age are required")

    with engine.connect() as conn:
        row = conn.execute(
            text(
                "update patients p set name = :name, age = :age, "
                "emergency_contact = :emergency_contact, gender = :gender, "
                "medical_notes = :medical_notes, "
                "emergency_contact_name = :emergency_contact_name, updated_at = now() "
                "where p.id = :id and ("
                "p.created_by = :me or exists ("
                "select 1 from shared_patients s "
                "where s.patient_id = p.id and s.caregiver_id = :me and s.revoked_at is null"
                ")) returning p.id"
            ),
            {
                "id": patient_id,
                "me": me,
                "name": name,
                "age": data.age,
                "emergency_contact": data.emergency_contact,
                "gender": data.gender,
                "medical_notes": data.medical_notes,
                "emergency_contact_name": data.emergency_contact_name,
            },
        ).first()
        conn.commit()

    if not row:
        raise HTTPException(404, "patient not found")

    return {"id": str(row[0]), "name": name, "age": data.age}

# Delete patients (logged in). Only the original creator can delete their patient.
@router.delete("/patients/{patient_id}")
def delete_patient(patient_id: UUID, me: UUID = Depends(current_user)):
    with engine.connect() as conn:
        row = conn.execute(
            text(
                "delete from patients "
                "where id = :id and created_by = :me returning id"
            ),
            {"id": patient_id, "me": me},
        ).first()
        conn.commit()

    if not row:
        raise HTTPException(404, "patient not found")

    return {"status": "deleted"}

# Generates claim code for patient (logged in). Generates a 6 characther code. Hasehs it and saves into token. No expiry.
@router.post("/patients/{patient_id}/code")
def make_patient_code(patient_id: UUID, me: UUID = Depends(current_user)):
    with engine.connect() as conn:
        access = conn.execute(
            text(
                "select 1 from patients p "
                "left join shared_patients s "
                "on s.patient_id = p.id and s.caregiver_id = :me and s.revoked_at is null "
                "where p.id = :id and (p.created_by = :me or s.caregiver_id = :me)"
            ),
            {"id": patient_id, "me": me},
        ).first()

        if not access:
            raise HTTPException(404, "patient not found")

        # raw code leaves here only, db keeps the hash
        code = secrets.token_hex(3).upper()
        conn.execute(
            text(
                "insert into tokens (token_hash, patient_id, created_by, code) "
                "values (:token_hash, :patient_id, :me, :code)"
            ),
            {
                "token_hash": hashlib.sha256(code.encode()).hexdigest(),
                "patient_id": patient_id,
                "me": me,
                # plaintext kept so the caregiver can view the code again (age still guards the claim)
                "code": code,
            },
        )
        conn.commit()

    return {"code": code}

# Show the claim code for a patient (logged in). Returns the latest unused code, makes a new one if it was already used.
@router.get("/patients/{patient_id}/code")
def get_patient_code(patient_id: UUID, me: UUID = Depends(current_user)):
    with engine.connect() as conn:
        access = conn.execute(
            text(
                "select 1 from patients p "
                "left join shared_patients s "
                "on s.patient_id = p.id and s.caregiver_id = :me and s.revoked_at is null "
                "where p.id = :id and (p.created_by = :me or s.caregiver_id = :me)"
            ),
            {"id": patient_id, "me": me},
        ).first()

        if not access:
            raise HTTPException(404, "patient not found")

        # which phone has this patient right now, so caregiver knows before handing out a code
        name_sql = "p.device_name, p.bound_at" if has_bind_cols(conn) else "null, null"
        bind = conn.execute(
            text(
                f"select p.device_id is not null, {name_sql}, "
                "(select max(used_at) from tokens where patient_id = p.id) "
                "from patients p where p.id = :id"
            ),
            {"id": patient_id},
        ).first()
        binding = {
            "bound": bool(bind[0]),
            "device_name": bind[1] if bind[0] else None,
            # older claims have no bound_at, last used code is close enough
            "bound_at": (bind[2] or bind[3]).isoformat() if bind[0] and (bind[2] or bind[3]) else None,
        }

        # only hand out a code that still works
        row = conn.execute(
            text(
                "select code from tokens "
                "where patient_id = :id and code is not null "
                "and used_at is null and revoked_at is null "
                "order by created_at desc limit 1"
            ),
            {"id": patient_id},
        ).first()
        if row:
            return {"code": row[0], **binding}

        # old one got used, make a fresh one (new phone takes over on claim)
        code = secrets.token_hex(3).upper()
        conn.execute(
            text(
                "insert into tokens (token_hash, patient_id, created_by, code) "
                "values (:token_hash, :patient_id, :me, :code)"
            ),
            {
                "token_hash": hashlib.sha256(code.encode()).hexdigest(),
                "patient_id": patient_id,
                "me": me,
                "code": code,
            },
        )
        conn.commit()

    return {"code": code, **binding}

# Share an existing patient to another caregiver. With validation.
@router.post("/patients/{patient_id}/share")
def share_patient(patient_id: UUID, data: ShareIn, me: UUID = Depends(current_user)):
    if data.caregiver_id == me:
        raise HTTPException(400, "cannot share to yourself")

    with engine.connect() as conn:
        own = conn.execute(
            text("select 1 from patients where id = :id and created_by = :me"),
            {"id": patient_id, "me": me},
        ).first()
        if not own:
            raise HTTPException(404, "patient not found")

        # no sharing strangers
        connected = conn.execute(
            text(
                "select 1 from connections "
                "where status = 'accepted' "
                "and ((sender_id = :me and receiver_id = :other) "
                "or (sender_id = :other and receiver_id = :me))"
            ),
            {"me": me, "other": data.caregiver_id},
        ).first()
        if not connected:
            raise HTTPException(400, "you are not connected with this caregiver")

        already = conn.execute(
            text(
                "select 1 from shared_patients "
                "where caregiver_id = :other and patient_id = :id and revoked_at is null"
            ),
            {"other": data.caregiver_id, "id": patient_id},
        ).first()
        if already:
            raise HTTPException(400, "patient already shared with this caregiver")

        conn.execute(
            text(
                "insert into shared_patients (caregiver_id, patient_id, shared_by) "
                "values (:other, :id, :me)"
            ),
            {"other": data.caregiver_id, "id": patient_id, "me": me},
        )
        conn.commit()

    return {"status": "shared"}
