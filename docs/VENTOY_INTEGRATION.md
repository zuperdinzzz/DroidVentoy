# Ventoy-compatible backend — implementation plan

## Why the app does not write disks yet
Ventoy installation modifies partition tables and writes boot code. Android's public Storage Access Framework exposes files, not raw block devices. On unrooted Android, the feasible route is USB Host API + USB Mass Storage Bulk-Only Transport (BOT) + SCSI commands to the USB device. This must be implemented and tested per controller/enclosure.

## Required milestones
1. Enumerate USB interfaces/endpoints and request user permission using `UsbManager`.
2. Implement BOT CBW/CSW and SCSI `INQUIRY`, `READ CAPACITY(10/16)`, `READ(10)`, `WRITE(10)`, `SYNCHRONIZE CACHE`.
3. Validate geometry and reject unsupported/ambiguous devices.
4. Port or invoke upstream Ventoy installer logic under its applicable license; preserve required notices and publish corresponding source changes.
5. Write GPT/MBR and boot assets with explicit confirmation; verify every written region.
6. Add robust recovery/error handling, power-loss warnings, SSD bridge compatibility tests.
7. Test Secure Boot / UEFI / legacy BIOS separately. Windows ISO and Linux ISO support depends on upstream Ventoy version and target firmware.

## Safety gates
- Never access `/dev/block` or internal phone storage.
- No disk write before device identity, capacity, and user confirmation are verified.
- Require a second confirmation showing exact USB model/capacity and warning that all contents will be erased.
- Abort on disconnect, short transfer, unsupported SCSI sense status, or uncertain geometry.
- Do not claim Secure Boot support until signed components and key workflow are integrated and tested.
