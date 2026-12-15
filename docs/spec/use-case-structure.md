# NLU-ECOFARM Use Case Structure

Use cases are grouped into three kinds:

- **Main** — directly triggered by an actor (Admin, Engineer, Farmer, Packer, Quality Control, User); one per business module.
- **«include»** — mandatory behavior shared by main use cases. The base use case cannot complete without it.
- **«extend»** — optional behavior attached to a base use case; runs only when its condition holds.

```mermaid
flowchart LR
    classDef actor fill:#d5e8d4,stroke:#82b366,stroke-width:2px
    classDef uc fill:#dae8fc,stroke:#6c8ebf
    classDef inc fill:#fff2cc,stroke:#d6b656
    classDef ext fill:#f8cecc,stroke:#b85450

    admin[ADMIN]:::actor
    engineer[ENGINEER]:::actor
    farmer[FARMER]:::actor
    packer[PACKER]:::actor
    qc[QUALITY_CONTROL]:::actor
    user[USER]:::actor

    subgraph boundary[NLU-ECOFARM System]
        MCB([UC-1: Manage Cultivation Batch]):::uc
        TCA([UC-2: Track Cultivation Activities]):::uc
        PPD([UC-3: Package Product for Distribution]):::uc
        SP([UC-4: Ship Product]):::uc
        VPA([UC-5: Verify Product Authenticity]):::uc
        MMD([UC-6: Manage Master Data]):::uc
        MUR([UC-7: Manage Users and Roles]):::uc
        RSL([UC-8: Review System Audit Logs]):::uc
        ABL([UC-9: Administer Blockchain Ledger]):::uc

        SIGNUP([UC-11: Sign Up]):::uc
        RESET([UC-12: Reset Password]):::uc

        AUTH([UC-10: Authenticate User]):::inc
        UEA([UC-13: Upload Event Attachment]):::inc
        ABC([UC-14: Anchor to Blockchain]):::inc

        EMAIL([UC-15: Send Email Notification]):::ext
        AUDIT([UC-16: Generate Audit Log Entry]):::ext
        RETRY([UC-17: Retry Failed Blockchain Anchor]):::ext
    end

    engineer --- MCB
    engineer --- TCA
    farmer --- MCB
    farmer --- TCA
    packer --- PPD
    packer --- SP
    qc --- SP
    admin --- VPA
    engineer --- VPA
    farmer --- VPA
    packer --- VPA
    qc --- VPA
    user --- VPA
    admin --- MMD
    engineer --- MMD
    admin --- MUR
    admin --- RSL
    admin --- ABL
    user --- SIGNUP
    user --- RESET

    MCB -.->|«include»| AUTH
    TCA -.->|«include»| AUTH
    PPD -.->|«include»| AUTH
    SP -.->|«include»| AUTH
    MMD -.->|«include»| AUTH
    MUR -.->|«include»| AUTH
    RSL -.->|«include»| AUTH
    ABL -.->|«include»| AUTH

    TCA -.->|«include»| UEA
    PPD -.->|«include»| ABC
    SP -.->|«include»| ABC

    EMAIL -.->|«extend»| SIGNUP
    EMAIL -.->|«extend»| RESET

    AUDIT -.->|«extend»| MCB
    AUDIT -.->|«extend»| TCA
    AUDIT -.->|«extend»| PPD
    AUDIT -.->|«extend»| SP
    AUDIT -.->|«extend»| MMD
    AUDIT -.->|«extend»| MUR
    AUDIT -.->|«extend»| ABL

    RETRY -.->|«extend»| ABC
```

## Module Mapping

| UC ID | Use case | Kind | Actor | Module |
|---|---|---|---|---|
| UC-1 | Manage Cultivation Batch | Main | ENGINEER, FARMER | `batch` |
| UC-2 | Track Cultivation Activities | Main | ENGINEER, FARMER | `event` + `attachment` |
| UC-3 | Package Product for Distribution | Main | PACKER | `packaging` |
| UC-4 | Ship Product | Main | PACKER, QUALITY_CONTROL | `shipment` |
| UC-5 | Verify Product Authenticity | Main | ADMIN, ENGINEER, FARMER, PACKER, QUALITY_CONTROL, USER | `ver` |
| UC-6 | Manage Master Data | Main | ADMIN, ENGINEER | `catalog` |
| UC-7 | Manage Users and Roles | Main | ADMIN | `user` |
| UC-8 | Review System Audit Logs | Main | ADMIN | `audit` |
| UC-9 | Administer Blockchain Ledger | Main | ADMIN | `blockchain` |
| UC-11 | Sign Up | Main (auth) | USER | `auth` |
| UC-12 | Reset Password | Main (auth) | USER | `auth` |
| UC-10 | Authenticate User | Include | — | `auth` |
| UC-13 | Upload Event Attachment | Include | — | `attachment` |
| UC-14 | Anchor to Blockchain | Include | — | `blockchain` |
| UC-15 | Send Email Notification | Extend | — | `email` |
| UC-16 | Generate Audit Log Entry | Extend | — | `audit` |
| UC-17 | Retry Failed Blockchain Anchor | Extend | — | `blockchain` |

## Notes

- **Authenticate User** is included by every protected operation (all Admin, Engineer, Farmer, Packer, and Quality Control use cases). Public use cases such as *Verify Product Authenticity* do not include it.
- **Sign Up** and **Reset Password** are auth-module use cases listed only because **Send Email Notification** extends them.
- **Generate Audit Log Entry** extends every mutating use case; read-only flows such as *Verify Product Authenticity* do not trigger it.
- **Anchor to Blockchain** is mandatory for both package and shipment; **Retry Failed Blockchain Anchor** runs only when the first anchor attempt fails.
