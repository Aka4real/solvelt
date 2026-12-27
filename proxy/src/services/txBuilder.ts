import {
  AccountRole,
  address,
  appendTransactionMessageInstructions,
  blockhash as asBlockhash,
  compileTransaction,
  createTransactionMessage,
  getAddressEncoder,
  getBase64EncodedWireTransaction,
  getProgramDerivedAddress,
  pipe,
  setTransactionMessageFeePayer,
  setTransactionMessageLifetimeUsingBlockhash,
  type Address,
  type Instruction,
} from "@solana/kit";
import {
  ASSOCIATED_TOKEN_PROGRAM_ID,
  MEMO_PROGRAM_ID,
  SYSTEM_PROGRAM_ID,
  TOKEN_PROGRAM_ID,
  USDC_DECIMALS,
} from "../constants.js";

const addressEncoder = getAddressEncoder();
const textEncoder = new TextEncoder();

function le64(value: bigint): Uint8Array {
  const bytes = new Uint8Array(8);
  new DataView(bytes.buffer).setBigUint64(0, value, true);
  return bytes;
}

function buildOptionalMemoInstruction(payerAddr: Address, memo?: string | null): Instruction | null {
  const trimmed = memo?.trim() ?? "";
  if (!trimmed) return null;
  const data = textEncoder.encode(trimmed);
  if (data.byteLength > 64) return null;
  return {
    programAddress: address(MEMO_PROGRAM_ID),
    accounts: [{ address: payerAddr, role: AccountRole.READONLY_SIGNER }],
    data,
  };
}

export async function deriveAssociatedTokenAddress(
  ownerBase58: string,
  mintBase58: string,
): Promise<Address> {
  const [ata] = await getProgramDerivedAddress({
    programAddress: address(ASSOCIATED_TOKEN_PROGRAM_ID),
    seeds: [
      addressEncoder.encode(address(ownerBase58)),
      addressEncoder.encode(address(TOKEN_PROGRAM_ID)),
      addressEncoder.encode(address(mintBase58)),
    ],
  });
  return ata;
}

export async function buildUsdcDirectTxBase64(params: {
  payer: string;
  merchant: string;
  usdcMint: string;
  amountAtomic: bigint;
  blockhash: string;
  lastValidBlockHeight: bigint;
  decimals?: number;
  memo?: string | null;
}): Promise<string> {
  if (params.amountAtomic <= 0n) {
    throw new Error("amountAtomic must be positive");
  }
  const decimals = params.decimals ?? USDC_DECIMALS;
  const payerAddr = address(params.payer);
  const merchantAddr = address(params.merchant);
  const mintAddr = address(params.usdcMint);
  const tokenProgAddr = address(TOKEN_PROGRAM_ID);
  const ataProgAddr = address(ASSOCIATED_TOKEN_PROGRAM_ID);
  const sysProgAddr = address(SYSTEM_PROGRAM_ID);

  const [sourceAta, destAta] = await Promise.all([
    deriveAssociatedTokenAddress(params.payer, params.usdcMint),
    deriveAssociatedTokenAddress(params.merchant, params.usdcMint),
  ]);

  const transferData = new Uint8Array(10);
  transferData[0] = 12; // SPL Token TransferChecked
  transferData.set(le64(params.amountAtomic), 1);
  transferData[9] = decimals & 0xff;

  const instructions: Instruction[] = [
    {
      programAddress: ataProgAddr,
      accounts: [
        { address: payerAddr, role: AccountRole.WRITABLE_SIGNER },
        { address: destAta, role: AccountRole.WRITABLE },
        { address: merchantAddr, role: AccountRole.READONLY },
        { address: mintAddr, role: AccountRole.READONLY },
        { address: sysProgAddr, role: AccountRole.READONLY },
        { address: tokenProgAddr, role: AccountRole.READONLY },
      ],
      data: new Uint8Array([1]), // CreateIdempotent
    },
    {
      programAddress: tokenProgAddr,
      accounts: [
        { address: sourceAta, role: AccountRole.WRITABLE },
        { address: mintAddr, role: AccountRole.READONLY },
        { address: destAta, role: AccountRole.WRITABLE },
        { address: payerAddr, role: AccountRole.WRITABLE_SIGNER },
      ],
      data: transferData,
    },
  ];

  const memoIx = buildOptionalMemoInstruction(payerAddr, params.memo);
  if (memoIx) {
    instructions.push(memoIx);
  }

  const message = pipe(
    createTransactionMessage({ version: "legacy" }),
    (tx) => setTransactionMessageFeePayer(payerAddr, tx),
    (tx) =>
      setTransactionMessageLifetimeUsingBlockhash(
        {
          blockhash: asBlockhash(params.blockhash),
          lastValidBlockHeight: params.lastValidBlockHeight,
        },
        tx,
      ),
    (tx) => appendTransactionMessageInstructions(instructions, tx),
  );

  const compiled = compileTransaction(message);
  return getBase64EncodedWireTransaction(compiled);
}

export function buildSolDirectTxBase64(params: {
  payer: string;
  merchant: string;
  lamports: bigint;
  blockhash: string;
  lastValidBlockHeight: bigint;
  memo?: string | null;
}): string {
  if (params.lamports <= 0n) {
    throw new Error("lamports must be positive");
  }
  const payerAddr = address(params.payer);
  const merchantAddr = address(params.merchant);
  const sysProgAddr = address(SYSTEM_PROGRAM_ID);

  // SystemProgram::Transfer = u32(2) LE + u64(lamports) LE
  const data = new Uint8Array(12);
  const view = new DataView(data.buffer);
  view.setUint32(0, 2, true);
  view.setBigUint64(4, params.lamports, true);

  const instructions: Instruction[] = [
    {
      programAddress: sysProgAddr,
      accounts: [
        { address: payerAddr, role: AccountRole.WRITABLE_SIGNER },
        { address: merchantAddr, role: AccountRole.WRITABLE },
      ],
      data,
    },
  ];

  const memoIx = buildOptionalMemoInstruction(payerAddr, params.memo);
  if (memoIx) {
    instructions.push(memoIx);
  }

  const message = pipe(
    createTransactionMessage({ version: "legacy" }),
    (tx) => setTransactionMessageFeePayer(payerAddr, tx),
    (tx) =>
      setTransactionMessageLifetimeUsingBlockhash(
        {
          blockhash: asBlockhash(params.blockhash),
          lastValidBlockHeight: params.lastValidBlockHeight,
        },
        tx,
      ),
    (tx) => appendTransactionMessageInstructions(instructions, tx),
  );

  const compiled = compileTransaction(message);
  return getBase64EncodedWireTransaction(compiled);
}
