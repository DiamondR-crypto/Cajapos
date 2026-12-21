const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_pos_owner";
const BOB_UID = "bob_other_store";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msOffset = 2000) {
  return new Date(Date.now() - msOffset);
}

function futureDate(msOffset = 60000) {
  return new Date(Date.now() + msOffset);
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

// --- PAYLOAD FACTORIES MIRRORING KOTLIN DTOs ---

function makeUserAccount(uid, ts = pastDate()) {
  return {
    userId: uid,
    email: "tienda@gmail.com",
    displayName: "Mi Tienda POS",
    lastActiveAt: ts,
    createdAt: ts,
    updatedAt: ts,
  };
}

function makeCompanyProfile(uid, ts = pastDate()) {
  return {
    userId: uid,
    googleEmail: "tienda@gmail.com",
    storeName: "Comercial Central C.A.",
    storeRif: "J-12345678-9",
    storePhone: "04141234567",
    storeAddress: "Av. Principal, Local 4",
    bcvRate: 52.45,
    minProfitMarginEnabled: true,
    minProfitMarginPercent: 30.0,
    cashRegisterCommissionEnabled: false,
    commissionEnabledRegisters: "1",
    createdAt: ts,
    updatedAt: ts,
  };
}

function makeProduct(uid, ts = pastDate()) {
  return {
    userId: uid,
    code: "7591234567890",
    name: "Harina de Maíz 1Kg",
    category: "Víveres",
    priceUsd: 1.5,
    stock: 25.0,
    costPriceUsd: 1.05,
    invoiceNumber: "FAC-001",
    taxExempt: true,
    hasCommission: false,
    commissionPercentage: 0.0,
    commissionAmountUsd: 0.0,
    recipe: false,
    combo: false,
    comboItemsJson: "",
    allowDecimalQuantity: false,
    priceModifiable: false,
    wholesalePriceUsd: 1.3,
    aisleNumber: "A1",
    aisleQuantity: 10.0,
    depotQuantity: 10.0,
    counterQuantity: 5.0,
    minStockAlertQuantity: 5.0,
    lowStockAlertEnabled: true,
    createdAt: ts,
    updatedAt: ts,
  };
}

function makeSale(uid, ts = pastDate()) {
  return {
    userId: uid,
    customerName: "Cliente Contado",
    customerDocument: "V-12345678",
    timestampMs: Date.now() - 1000,
    rateBcv: 52.45,
    totalUsd: 15.0,
    totalBs: 786.75,
    paymentCashUsd: 10.0,
    paymentMobileBs: 0.0,
    paymentCardBs: 0.0,
    paymentCreditUsd: 0.0,
    paymentCasheaUsd: 5.0,
    creditPaid: true,
    creditPaidAmountUsd: 0.0,
    creditDueDate: 0,
    creditNotes: "",
    igtfUsd: 0.3,
    igtfBs: 15.74,
    baseTaxableUsd: 0.0,
    baseExemptUsd: 14.7,
    ivaUsd: 0.0,
    discountUsd: 0.0,
    cashierName: "Admin",
    cashRegisterNumber: "Caja 1",
    totalCommissionUsd: 0.0,
    retencionIvaUsd: 0.0,
    retencionIvaPercentage: 0.0,
    retencionIslrUsd: 0.0,
    retencionIslrPercentage: 0.0,
    withholdingVoucherNumber: "",
    withholdingStatus: "NINGUNA",
    deviceId: "device_1",
    createdAt: ts,
    updatedAt: ts,
  };
}

function makeSaleItem(uid, saleCloudId = "sale_1", productCloudId = "prod_1", ts = pastDate()) {
  return {
    userId: uid,
    saleCloudId,
    productCloudId,
    productName: "Harina de Maíz 1Kg",
    quantity: 2.0,
    priceUsd: 1.5,
    taxExempt: true,
    commissionUsd: 0.0,
    createdAt: ts,
    updatedAt: ts,
  };
}

function makeCustomer(uid, ts = pastDate()) {
  return {
    userId: uid,
    name: "María Pérez",
    documentId: "V-20111222",
    address: "Calle 5",
    phone: "04125556677",
    clientType: "ORDINARIO",
    withholdingAgent: false,
    ivaRetentionPercentage: 0.0,
    islrRetentionPercentage: 0.0,
    createdAt: ts,
    updatedAt: ts,
  };
}

function makeQuote(uid, ts = pastDate()) {
  return {
    userId: uid,
    quoteNumber: "PRE-0001",
    customerName: "Empresa XYZ",
    customerDocument: "J-99988877-1",
    customerPhone: "04241112233",
    timestampMs: Date.now() - 1000,
    validityDays: 15,
    validUntil: Date.now() + 15 * 86400000,
    rateBcv: 52.45,
    baseTaxableUsd: 100.0,
    baseExemptUsd: 0.0,
    ivaUsd: 16.0,
    discountUsd: 0.0,
    totalUsd: 116.0,
    totalBs: 6084.2,
    notesOrConditions: "Precios sujetos a tasa BCV",
    status: "VIGENTE",
    cashierName: "Admin",
    cashRegisterNumber: "Caja 1",
    createdAt: ts,
    updatedAt: ts,
  };
}

function makeQuoteItem(uid, quoteCloudId = "quote_1", productCloudId = "prod_1", ts = pastDate()) {
  return {
    userId: uid,
    quoteCloudId,
    productCloudId,
    productName: "Harina de Maíz 1Kg",
    quantity: 5.0,
    priceUsd: 1.5,
    taxExempt: true,
    createdAt: ts,
    updatedAt: ts,
  };
}

function makeDeliveryNote(uid, ts = pastDate()) {
  return {
    userId: uid,
    noteNumber: "NE-0001",
    customerName: "Distribuidora Norte",
    customerDocument: "J-55544433-2",
    recipientName: "Carlos Gómez",
    reasonOrObservation: "Despacho por encomienda",
    timestampMs: Date.now() - 1000,
    totalEstimatedUsd: 45.0,
    totalEstimatedBs: 2360.25,
    rateBcv: 52.45,
    status: "ENTREGADO",
    cashierName: "Admin",
    cashRegisterNumber: "Caja 1",
    displayCurrency: "USD",
    createdAt: ts,
    updatedAt: ts,
  };
}

function makeDeliveryNoteItem(uid, deliveryNoteCloudId = "dn_1", productCloudId = "prod_1", ts = pastDate()) {
  return {
    userId: uid,
    deliveryNoteCloudId,
    productCloudId,
    productName: "Harina de Maíz 1Kg",
    quantity: 3.0,
    priceUsd: 1.5,
    createdAt: ts,
    updatedAt: ts,
  };
}

function makeExpense(uid, ts = pastDate()) {
  return {
    userId: uid,
    category: "Servicios",
    invoiceNumber: "G-001",
    amountUsd: 25.0,
    amountBs: 1311.25,
    bcvRateUsed: 52.45,
    paymentMethod: "Pago Móvil",
    description: "Internet fibra óptica",
    timestampMs: Date.now() - 1000,
    registeredBy: "Admin",
    createdAt: ts,
    updatedAt: ts,
  };
}

function makeSupplier(uid, ts = pastDate()) {
  return {
    userId: uid,
    name: "Alimentos del Sur",
    documentId: "J-30111222-3",
    phone: "02129998877",
    address: "Zona Industrial",
    createdAt: ts,
    updatedAt: ts,
  };
}

function makePurchaseInvoice(uid, supplierCloudId = "sup_1", ts = pastDate()) {
  return {
    userId: uid,
    supplierCloudId,
    invoiceNumber: "FC-9001",
    timestampMs: Date.now() - 1000,
    totalAmount: 250.0,
    description: "Reposición semanal",
    paid: false,
    paidTimestamp: 0,
    dueDate: Date.now() + 7 * 86400000,
    paymentNotes: "",
    subtotalUsd: 215.52,
    taxAmountUsd: 34.48,
    retencionIvaUsd: 25.86,
    retencionIvaPercentage: 75.0,
    retencionIslrUsd: 0.0,
    retencionIslrPercentage: 0.0,
    withholdingVoucherNumber: "",
    withholdingStatus: "PENDIENTE",
    createdAt: ts,
    updatedAt: ts,
  };
}

function makePosUser(uid, ts = pastDate()) {
  return {
    userId: uid,
    username: "Cajero 1",
    pin: "1234",
    role: "CAJERO",
    avatarUrl: "",
    earnCommission: true,
    allowedModules: "",
    createdAt: ts,
    updatedAt: ts,
  };
}

function makeDevice(uid, ts = pastDate()) {
  return {
    userId: uid,
    deviceModel: "Samsung Galaxy Tab",
    googleEmail: "tienda@gmail.com",
    lastActiveAt: ts,
    createdAt: ts,
    updatedAt: ts,
  };
}

function makeEncryptedBackup(uid, ts = pastDate()) {
  return {
    userId: uid,
    googleEmail: "tienda@gmail.com",
    storeName: "Comercial Central C.A.",
    storeRif: "J-12345678-9",
    deviceId: "device_1",
    deviceModel: "Samsung Galaxy Tab",
    formatVersion: 2,
    productsCount: 25,
    salesCount: 10,
    customersCount: 8,
    exportedAtMs: Date.now() - 1000,
    encryptedPayload: "Q0FKQVBPU19FTkNfR1pJUF9WMg==",
    createdAt: ts,
    updatedAt: ts,
  };
}

// --- TESTS ---

test("Unauthenticated users: denied on root, users/{uid}, and all subcollections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("products").get());
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("products").doc("prod_1").set(makeProduct(ALICE_UID))
  );
  await assertFails(unauth.collection("unknown_root").get());
});

test("Cross-user isolation: Bob cannot read, list, create, update, or delete Alice's store data", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(makeUserAccount(ALICE_UID)));
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("products").doc("prod_1").set(makeProduct(ALICE_UID))
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("sales").doc("sale_1").set(makeSale(ALICE_UID))
  );

  // Bob cannot list or get Alice's docs
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("products").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("products").doc("prod_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("sales").get());

  // Bob cannot create or update or delete under Alice's UID (even with Bob's userId in payload)
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("products").doc("prod_2").set(makeProduct(BOB_UID))
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("products").doc("prod_1").update({
      stock: 0,
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("products").doc("prod_1").delete()
  );
});

test("Owner creates and queries all 15 collections/subcollections matching Kotlin DTOs", async () => {
  const db = testEnv.authenticatedContext(ALICE_UID).firestore();
  const userRef = db.collection("users").doc(ALICE_UID);

  await assertSucceeds(userRef.set(makeUserAccount(ALICE_UID)));
  await assertSucceeds(userRef.collection("company_profile").doc("main").set(makeCompanyProfile(ALICE_UID)));
  await assertSucceeds(userRef.collection("products").doc("prod_1").set(makeProduct(ALICE_UID)));
  await assertSucceeds(userRef.collection("sales").doc("sale_1").set(makeSale(ALICE_UID)));
  await assertSucceeds(userRef.collection("sale_items").doc("si_1").set(makeSaleItem(ALICE_UID)));
  await assertSucceeds(userRef.collection("customers").doc("cust_1").set(makeCustomer(ALICE_UID)));
  await assertSucceeds(userRef.collection("quotes").doc("quote_1").set(makeQuote(ALICE_UID)));
  await assertSucceeds(userRef.collection("quote_items").doc("qi_1").set(makeQuoteItem(ALICE_UID)));
  await assertSucceeds(userRef.collection("delivery_notes").doc("dn_1").set(makeDeliveryNote(ALICE_UID)));
  await assertSucceeds(userRef.collection("delivery_note_items").doc("dni_1").set(makeDeliveryNoteItem(ALICE_UID)));
  await assertSucceeds(userRef.collection("expenses").doc("exp_1").set(makeExpense(ALICE_UID)));
  await assertSucceeds(userRef.collection("suppliers").doc("sup_1").set(makeSupplier(ALICE_UID)));
  await assertSucceeds(userRef.collection("purchase_invoices").doc("pi_1").set(makePurchaseInvoice(ALICE_UID)));
  await assertSucceeds(userRef.collection("pos_users").doc("pu_1").set(makePosUser(ALICE_UID)));
  await assertSucceeds(userRef.collection("devices").doc("dev_1").set(makeDevice(ALICE_UID)));

  // List queries matching Kotlin snapshots() listeners
  const subcollections = [
    "company_profile",
    "products",
    "sales",
    "sale_items",
    "customers",
    "quotes",
    "quote_items",
    "delivery_notes",
    "delivery_note_items",
    "expenses",
    "suppliers",
    "purchase_invoices",
    "pos_users",
    "devices",
  ];
  for (const col of subcollections) {
    await assertSucceeds(userRef.collection(col).get());
  }
});

test("Multi-device partial updates, atomic stock deduction, and immutable field enforcement", async () => {
  const db = testEnv.authenticatedContext(ALICE_UID).firestore();
  const userRef = db.collection("users").doc(ALICE_UID);

  await assertSucceeds(userRef.set(makeUserAccount(ALICE_UID)));
  await assertSucceeds(userRef.collection("company_profile").doc("main").set(makeCompanyProfile(ALICE_UID)));
  await assertSucceeds(userRef.collection("products").doc("prod_1").set(makeProduct(ALICE_UID)));
  await assertSucceeds(userRef.collection("sales").doc("sale_1").set(makeSale(ALICE_UID)));
  await assertSucceeds(userRef.collection("customers").doc("cust_1").set(makeCustomer(ALICE_UID)));
  await assertSucceeds(userRef.collection("quotes").doc("quote_1").set(makeQuote(ALICE_UID)));
  await assertSucceeds(userRef.collection("delivery_notes").doc("dn_1").set(makeDeliveryNote(ALICE_UID)));
  await assertSucceeds(userRef.collection("purchase_invoices").doc("pi_1").set(makePurchaseInvoice(ALICE_UID)));
  await assertSucceeds(userRef.collection("pos_users").doc("pu_1").set(makePosUser(ALICE_UID)));
  await assertSucceeds(userRef.collection("devices").doc("dev_1").set(makeDevice(ALICE_UID)));

  // Valid partial stock decrement (like concurrent POS sale transaction)
  await assertSucceeds(
    userRef.collection("products").doc("prod_1").update({
      stock: 23.0,
      updatedAt: pastDate(200),
    })
  );

  // Valid partial company BCV update
  await assertSucceeds(
    userRef.collection("company_profile").doc("main").update({
      bcvRate: 53.1,
      updatedAt: pastDate(200),
    })
  );

  // Valid partial sale credit payment & withholding update
  await assertSucceeds(
    userRef.collection("sales").doc("sale_1").update({
      creditPaid: true,
      creditPaidAmountUsd: 15.0,
      creditNotes: "Pagado en efectivo",
      updatedAt: pastDate(200),
    })
  );

  // Valid quote status transition VIGENTE -> ACEPTADO -> ANULADO, then locked
  await assertSucceeds(
    userRef.collection("quotes").doc("quote_1").update({
      status: "ACEPTADO",
      updatedAt: pastDate(200),
    })
  );
  await assertSucceeds(
    userRef.collection("quotes").doc("quote_1").update({
      status: "ANULADO",
      updatedAt: pastDate(150),
    })
  );
  // Once ANULADO, subsequent mutation must be rejected
  await assertFails(
    userRef.collection("quotes").doc("quote_1").update({
      status: "FACTURADO",
      updatedAt: pastDate(100),
    })
  );

  // Valid delivery note cancellation then locked
  await assertSucceeds(
    userRef.collection("delivery_notes").doc("dn_1").update({
      status: "ANULADO",
      updatedAt: pastDate(150),
    })
  );
  await assertFails(
    userRef.collection("delivery_notes").doc("dn_1").update({
      status: "FACTURADO",
      updatedAt: pastDate(100),
    })
  );

  // Valid purchase invoice payment update
  await assertSucceeds(
    userRef.collection("purchase_invoices").doc("pi_1").update({
      paid: true,
      paidTimestamp: Date.now(),
      paymentNotes: "Transferencia",
      updatedAt: pastDate(100),
    })
  );

  // Valid POS user update and device heartbeat
  await assertSucceeds(
    userRef.collection("pos_users").doc("pu_1").update({
      pin: "9999",
      updatedAt: pastDate(100),
    })
  );
  await assertSucceeds(
    userRef.collection("devices").doc("dev_1").update({
      lastActiveAt: pastDate(100),
      updatedAt: pastDate(100),
    })
  );

  // Reject mutating immutable createdAt or userId
  await assertFails(
    userRef.collection("products").doc("prod_1").update({
      createdAt: pastDate(50),
      updatedAt: pastDate(50),
    })
  );
  await assertFails(
    userRef.collection("products").doc("prod_1").update({
      userId: BOB_UID,
      updatedAt: pastDate(50),
    })
  );
});

test("Validation & security rejections: extra id key, future timestamp, negative numbers, invalid enum", async () => {
  const db = testEnv.authenticatedContext(ALICE_UID).firestore();
  const userRef = db.collection("users").doc(ALICE_UID);

  // Reject extra @DocumentId 'id' field on create
  await assertFails(
    userRef.collection("products").doc("prod_extra_id").set({
      id: "prod_extra_id",
      ...makeProduct(ALICE_UID),
    })
  );

  // Reject future createdAt / updatedAt
  await assertFails(
    userRef.collection("products").doc("prod_future").set(makeProduct(ALICE_UID, futureDate()))
  );

  // Reject negative stock or negative price
  await assertFails(
    userRef.collection("products").doc("prod_neg_stock").set({
      ...makeProduct(ALICE_UID),
      stock: -1,
    })
  );
  await assertFails(
    userRef.collection("products").doc("prod_neg_price").set({
      ...makeProduct(ALICE_UID),
      priceUsd: -0.5,
    })
  );

  // Reject empty product name
  await assertFails(
    userRef.collection("products").doc("prod_empty_name").set({
      ...makeProduct(ALICE_UID),
      name: "",
    })
  );

  // Reject invalid quote status and role escalation / invalid role
  await assertFails(
    userRef.collection("quotes").doc("quote_bad_status").set({
      ...makeQuote(ALICE_UID),
      status: "INVALIDO",
    })
  );
  await assertFails(
    userRef.collection("pos_users").doc("pu_bad_role").set({
      ...makePosUser(ALICE_UID),
      role: "SUPERADMIN_HACK",
    })
  );

  // Reject userId spoofing on create
  await assertFails(
    userRef.collection("products").doc("prod_spoof").set(makeProduct(BOB_UID))
  );

  // Reject extra shadow key on update
  await assertSucceeds(userRef.collection("products").doc("prod_ok").set(makeProduct(ALICE_UID)));
  await assertFails(
    userRef.collection("products").doc("prod_ok").update({
      isAdmin: true,
      updatedAt: pastDate(100),
    })
  );
});

test("Encrypted JSON backups: owner creates, updates in-place (modifying previous doc), and cross-user/invalid payloads fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const aliceBackupRef = aliceDb.collection("users").doc(ALICE_UID).collection("encrypted_backups").doc("latest");

  // Unauthenticated denied
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("encrypted_backups").doc("latest").get()
  );

  // Owner create succeeds
  await assertSucceeds(aliceBackupRef.set(makeEncryptedBackup(ALICE_UID)));

  // Owner read & list succeeds
  await assertSucceeds(aliceBackupRef.get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("encrypted_backups").get());

  // Owner updates in-place (every 20 min overwrite modifying the previous doc)
  await assertSucceeds(
    aliceBackupRef.update({
      deviceId: "device_2",
      deviceModel: "Xiaomi Pad 6",
      productsCount: 30,
      salesCount: 14,
      customersCount: 9,
      exportedAtMs: Date.now(),
      encryptedPayload: "VVBEQVRFRF9FTkNSWVBURURfUEFZTE9BRA==",
      updatedAt: pastDate(100),
    })
  );

  // Cross-user Bob cannot read, overwrite, or delete Alice's encrypted backup
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("encrypted_backups").doc("latest").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("encrypted_backups").doc("latest").update({
      encryptedPayload: "SElKQUNLRUQ=",
      updatedAt: pastDate(50),
    })
  );

  // Empty encryptedPayload or immutable createdAt change must fail
  await assertFails(
    aliceBackupRef.update({
      encryptedPayload: "",
      updatedAt: pastDate(50),
    })
  );
  await assertFails(
    aliceBackupRef.update({
      createdAt: pastDate(50),
      updatedAt: pastDate(50),
    })
  );
});

function makeAccountLicense(email, ts = pastDate(), overrides = {}) {
  return {
    email: email.toLowerCase(),
    ownerUid: "",
    active: false,
    status: "LIMITED",
    planCode: "NONE",
    planLabel: "Sin Licencia",
    durationMonths: 0,
    activatedAtMs: 0,
    expiryTimestampMs: 0,
    unlimitedInventory: false,
    customProductLimit: 10,
    unlimitedDailyInvoices: false,
    customDailyInvoiceLimit: 5,
    maxDevices: 1,
    fullTime: false,
    notes: "",
    updatedByEmail: email.toLowerCase(),
    assistantMode: "OFF",
    assistantWebSearch: false,
    assistantDailyTurns: 0,
    assistantDailyLiveMinutes: 0,
    assistantTurnsPerMinute: 6,
    assistantRoles: "ADMIN,SUPERVISOR",
    assistantWhenExhausted: "LOCAL",
    ordersEnabled: false,
    ordersLabel: "Pedidos",
    ordersRoles: "ADMIN,SUPERVISOR,CASHIER",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

test("Account licenses: email verification, self-registration limits, admin time-plan activation/deactivation, and spoofing protection", async () => {
  const adminUid = "admin_leornard";
  const adminEmail = "leornardcano@gmail.com";
  const aliceEmail = "cliente.caja@gmail.com";
  const bobEmail = "otro.comercio@gmail.com";

  const adminDb = testEnv.authenticatedContext(adminUid, {
    email: adminEmail,
    email_verified: true,
  }).firestore();

  const spoofedAdminDb = testEnv.authenticatedContext("hacker_uid", {
    email: adminEmail,
    email_verified: false,
  }).firestore();

  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: aliceEmail,
    email_verified: true,
  }).firestore();

  const bobDb = testEnv.authenticatedContext(BOB_UID, {
    email: bobEmail,
    email_verified: true,
  }).firestore();

  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const aliceDocId = "lic_cliente_caja_1234";
  const bobDocId = "lic_otro_comercio_5678";

  // 1. Unauthenticated access denied
  await assertFails(unauthDb.collection("account_licenses").doc(aliceDocId).get());
  await assertFails(unauthDb.collection("account_licenses").where("email", "==", aliceEmail).get());

  // 2. Non-admin owner can self-register an inactive LIMITED record for their own email
  await assertSucceeds(
    aliceDb.collection("account_licenses").doc(aliceDocId).set(
      makeAccountLicense(aliceEmail, pastDate(), { ownerUid: ALICE_UID })
    )
  );

  // 3. Non-admin CANNOT self-activate or grant themselves a 1-year / 5-year / lifetime license
  await assertFails(
    aliceDb.collection("account_licenses").doc("lic_alice_hack").set(
      makeAccountLicense(aliceEmail, pastDate(), {
        ownerUid: ALICE_UID,
        active: true,
        status: "ACTIVE",
        planCode: "1_YEAR",
        planLabel: "1 Año",
        durationMonths: 12,
        activatedAtMs: Date.now(),
        expiryTimestampMs: Date.now() + 365 * 86400000,
        unlimitedInventory: true,
        customProductLimit: 999999,
        unlimitedDailyInvoices: true,
        customDailyInvoiceLimit: 999999,
        fullTime: true,
      })
    )
  );
  await assertFails(
    aliceDb.collection("account_licenses").doc(aliceDocId).update({
      active: true,
      status: "ACTIVE",
      updatedAt: pastDate(100),
    })
  );

  // 4. Spoofed unverified admin email CANNOT read all or activate licenses
  await assertFails(spoofedAdminDb.collection("account_licenses").get());
  await assertFails(
    spoofedAdminDb.collection("account_licenses").doc(aliceDocId).update({
      active: true,
      status: "ACTIVE",
      updatedAt: pastDate(100),
    })
  );

  // 5. Non-admin owner CAN query/list only their own email and read their own doc; CANNOT list all or read Bob's
  await assertSucceeds(
    aliceDb.collection("account_licenses").where("email", "==", aliceEmail).get()
  );
  await assertSucceeds(aliceDb.collection("account_licenses").doc(aliceDocId).get());
  await assertFails(aliceDb.collection("account_licenses").get());

  // 6. Verified Admin activates Alice with 3 MONTHS, updates to 5 YEARS, and deactivates Alice
  const now = Date.now();
  await assertSucceeds(
    adminDb.collection("account_licenses").doc(aliceDocId).update({
      active: true,
      status: "ACTIVE",
      planCode: "3_MONTHS",
      planLabel: "3 Meses",
      durationMonths: 3,
      activatedAtMs: now,
      expiryTimestampMs: now + 90 * 86400000,
      unlimitedInventory: true,
      customProductLimit: 999999,
      unlimitedDailyInvoices: true,
      customDailyInvoiceLimit: 999999,
      maxDevices: 3,
      fullTime: true,
      notes: "Pago verificado 3 meses",
      updatedByEmail: adminEmail,
      updatedAt: pastDate(50),
    })
  );

  // Admin creates Bob directly with 1_YEAR
  await assertSucceeds(
    adminDb.collection("account_licenses").doc(bobDocId).set(
      makeAccountLicense(bobEmail, pastDate(), {
        active: true,
        status: "ACTIVE",
        planCode: "1_YEAR",
        planLabel: "1 Año",
        durationMonths: 12,
        activatedAtMs: now,
        expiryTimestampMs: now + 365 * 86400000,
        unlimitedInventory: true,
        customProductLimit: 999999,
        unlimitedDailyInvoices: true,
        customDailyInvoiceLimit: 999999,
        fullTime: true,
        updatedByEmail: adminEmail,
      })
    )
  );

  // Admin can list all licenses across emails
  await assertSucceeds(adminDb.collection("account_licenses").get());

  // Cross-user isolation: Alice cannot read Bob's license
  await assertFails(aliceDb.collection("account_licenses").doc(bobDocId).get());
  await assertFails(
    aliceDb.collection("account_licenses").where("email", "==", bobEmail).get()
  );

  // Admin changes Alice to 5_YEARS and then deactivates Alice
  await assertSucceeds(
    adminDb.collection("account_licenses").doc(aliceDocId).update({
      planCode: "5_YEARS",
      planLabel: "5 Años",
      durationMonths: 60,
      expiryTimestampMs: now + 1825 * 86400000,
      updatedByEmail: adminEmail,
      updatedAt: pastDate(20),
    })
  );
  await assertSucceeds(
    adminDb.collection("account_licenses").doc(aliceDocId).update({
      active: false,
      status: "DISABLED",
      notes: "Licencia desactivada desde Firebase",
      updatedByEmail: adminEmail,
      updatedAt: pastDate(10),
    })
  );
});

test("Account licenses: create and update with all 7 assistant fields succeeds for admin", async () => {
  const adminUid = "admin_leornard";
  const adminEmail = "leornardcano@gmail.com";
  const targetEmail = "tienda.asistente@gmail.com";
  const docId = "lic_tienda_asistente_0001";

  const adminDb = testEnv.authenticatedContext(adminUid, {
    email: adminEmail,
    email_verified: true,
  }).firestore();

  await assertSucceeds(
    adminDb.collection("account_licenses").doc(docId).set(
      makeAccountLicense(targetEmail, pastDate(), {
        active: true,
        status: "ACTIVE",
        planCode: "1_MONTH",
        planLabel: "1 Mes",
        durationMonths: 1,
        activatedAtMs: Date.now(),
        expiryTimestampMs: Date.now() + 30 * 86400000,
        unlimitedInventory: true,
        customProductLimit: 999999,
        unlimitedDailyInvoices: true,
        customDailyInvoiceLimit: 999999,
        maxDevices: 3,
        fullTime: true,
        updatedByEmail: adminEmail,
        assistantMode: "TEXT",
        assistantWebSearch: true,
        assistantDailyTurns: 50,
        assistantDailyLiveMinutes: 15,
        assistantTurnsPerMinute: 8,
        assistantRoles: "ADMIN,SUPERVISOR,CASHIER",
        assistantWhenExhausted: "LOCAL",
      })
    )
  );

  await assertSucceeds(
    adminDb.collection("account_licenses").doc(docId).update({
      assistantMode: "LIVE",
      assistantWebSearch: false,
      assistantDailyTurns: 100,
      assistantDailyLiveMinutes: 30,
      assistantTurnsPerMinute: 10,
      assistantRoles: "ADMIN,SUPERVISOR",
      assistantWhenExhausted: "BLOCK",
      updatedByEmail: adminEmail,
      updatedAt: pastDate(50),
    })
  );
});

test("Account licenses: rejects invalid enum values for assistantMode and assistantWhenExhausted", async () => {
  const adminUid = "admin_leornard";
  const adminEmail = "leornardcano@gmail.com";
  const targetEmail = "tienda.invalida@gmail.com";
  const docId = "lic_tienda_invalida_0002";

  const adminDb = testEnv.authenticatedContext(adminUid, {
    email: adminEmail,
    email_verified: true,
  }).firestore();

  await assertFails(
    adminDb.collection("account_licenses").doc(docId).set(
      makeAccountLicense(targetEmail, pastDate(), {
        updatedByEmail: adminEmail,
        assistantMode: "TURBO",
      })
    )
  );

  await assertFails(
    adminDb.collection("account_licenses").doc(docId).set(
      makeAccountLicense(targetEmail, pastDate(), {
        updatedByEmail: adminEmail,
        assistantWhenExhausted: "DELETE",
      })
    )
  );

  await assertSucceeds(
    adminDb.collection("account_licenses").doc(docId).set(
      makeAccountLicense(targetEmail, pastDate(), {
        updatedByEmail: adminEmail,
        assistantMode: "LOCAL",
        assistantWhenExhausted: "LOCAL",
      })
    )
  );

  await assertFails(
    adminDb.collection("account_licenses").doc(docId).update({
      assistantMode: "ULTRA",
      updatedAt: pastDate(50),
    })
  );

  await assertFails(
    adminDb.collection("account_licenses").doc(docId).update({
      assistantWhenExhausted: "IGNORE",
      updatedAt: pastDate(40),
    })
  );
});

function makeOrder(uid, ts = pastDate(), overrides = {}) {
  const nowMs = Date.now() - 1000;
  return {
    userId: uid,
    orderNumber: 1,
    saleCloudId: "",
    saleLocalId: 0,
    customerName: "Cliente Pedido",
    customerDocument: "V-12345678",
    tableLabel: "Mesa 4",
    origin: "MANUAL",
    status: "PENDIENTE",
    paymentStatus: "POR_COBRAR",
    linesCount: 2,
    totalUsd: 12.5,
    notes: "Sin cebolla",
    createdAtMs: nowMs,
    updatedAtMs: nowMs,
    createdByUsername: "Cajero 1",
    createdByRole: "CASHIER",
    statusChangedAtMs: nowMs,
    statusChangedBy: "Cajero 1",
    deliveredAtMs: 0,
    cancelledAtMs: 0,
    cancelledBy: "",
    cancelReason: "",
    chargedAtMs: 0,
    chargedBy: "",
    stockShortageAtCharge: false,
    readyNotifiedAtMs: 0,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function makeOrderItem(uid, orderCloudId = "ord_1_123456", ts = pastDate(), overrides = {}) {
  return {
    userId: uid,
    orderCloudId,
    productCloudId: "prod_1",
    productName: "Hamburguesa",
    quantity: 2.0,
    priceUsd: 6.25,
    taxExempt: false,
    notes: "",
    position: 0,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

test("Account licenses: ordersEnabled, ordersLabel, and ordersRoles create/update and validation", async () => {
  const adminUid = "admin_leornard";
  const adminEmail = "leornardcano@gmail.com";
  const docId = "lic_tienda_pedidos_0001";

  const adminDb = testEnv.authenticatedContext(adminUid, {
    email: adminEmail,
    email_verified: true,
  }).firestore();

  await assertSucceeds(
    adminDb.collection("account_licenses").doc(docId).set(
      makeAccountLicense("pedidos@gmail.com", pastDate(), {
        active: true,
        status: "ACTIVE",
        planCode: "1_MONTH",
        planLabel: "1 Mes",
        durationMonths: 1,
        updatedByEmail: adminEmail,
        ordersEnabled: true,
        ordersLabel: "Comandas",
        ordersRoles: "ADMIN,SUPERVISOR,CASHIER",
      })
    )
  );

  await assertSucceeds(
    adminDb.collection("account_licenses").doc(docId).update({
      ordersEnabled: false,
      ordersLabel: "Pedidos",
      ordersRoles: "ADMIN,SUPERVISOR",
      updatedByEmail: adminEmail,
      updatedAt: pastDate(50),
    })
  );

  // Reject label longer than 40 chars
  await assertFails(
    adminDb.collection("account_licenses").doc(docId).update({
      ordersLabel: "A".repeat(41),
      updatedByEmail: adminEmail,
      updatedAt: pastDate(40),
    })
  );
});

test("Orders and order_items: create, valid transitions, charge linking, rejections, and isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceRef = aliceDb.collection("users").doc(ALICE_UID);
  const orderId = "ord_1_123456";

  // Create order + item as owner
  await assertSucceeds(aliceRef.collection("orders").doc(orderId).set(makeOrder(ALICE_UID)));
  await assertSucceeds(aliceRef.collection("order_items").doc(`${orderId}_0`).set(makeOrderItem(ALICE_UID, orderId)));

  // Cross-user isolation
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("orders").doc(orderId).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("orders").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("order_items").get());

  // Reject invalid status on create
  await assertFails(
    aliceRef.collection("orders").doc("ord_bad").set(makeOrder(ALICE_UID, pastDate(), { status: "COCINANDO" }))
  );

  // Reject skipping PENDIENTE -> ENTREGADO directly
  await assertFails(
    aliceRef.collection("orders").doc(orderId).update({
      status: "ENTREGADO",
      statusChangedAtMs: Date.now(),
      statusChangedBy: "Cocina",
      updatedAt: pastDate(80),
    })
  );

  // Valid transition: PENDIENTE -> EN_REVISION
  await assertSucceeds(
    aliceRef.collection("orders").doc(orderId).update({
      status: "EN_REVISION",
      statusChangedAtMs: Date.now(),
      statusChangedBy: "Cocina",
      updatedAt: pastDate(70),
    })
  );

  // Valid atomic charge update: POR_COBRAR -> COBRADO
  await assertSucceeds(
    aliceRef.collection("orders").doc(orderId).update({
      paymentStatus: "COBRADO",
      saleCloudId: "sale_100",
      saleLocalId: 100,
      chargedAtMs: Date.now(),
      chargedBy: "Cajero 1",
      stockShortageAtCharge: false,
      updatedAt: pastDate(60),
    })
  );

  // Reject reverting COBRADO -> POR_COBRAR
  await assertFails(
    aliceRef.collection("orders").doc(orderId).update({
      paymentStatus: "POR_COBRAR",
      updatedAt: pastDate(50),
    })
  );

  // Valid transition: EN_REVISION -> ENTREGADO
  await assertSucceeds(
    aliceRef.collection("orders").doc(orderId).update({
      status: "ENTREGADO",
      deliveredAtMs: Date.now(),
      statusChangedAtMs: Date.now(),
      statusChangedBy: "Cocina",
      updatedAt: pastDate(40),
    })
  );

  // Terminal state: ENTREGADO -> PENDIENTE rejected
  await assertFails(
    aliceRef.collection("orders").doc(orderId).update({
      status: "PENDIENTE",
      updatedAt: pastDate(30),
    })
  );

  // Valid POS user with ORDERS role
  await assertSucceeds(
    aliceRef.collection("pos_users").doc("pu_orders").set({
      ...makePosUser(ALICE_UID),
      role: "ORDERS",
      allowedModules: "orders",
    })
  );
});

test("SmartList286: optional catalog* license fields and compact catalog/state index rules", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const adminDb = testEnv
    .authenticatedContext("admin_uid", {
      email: "leornardcano@gmail.com",
      email_verified: true,
    })
    .firestore();

  // 1) Admin can create a license WITH optional catalog* fields
  const licRef = adminDb.collection("account_licenses").doc("lic_smartlist_test");
  await assertSucceeds(
    licRef.set({
      email: "catalogo@gmail.com",
      ownerUid: ALICE_UID,
      active: true,
      status: "ACTIVE",
      planCode: "1_MONTH",
      planLabel: "1 Mes",
      durationMonths: 1,
      activatedAtMs: Date.now() - 1000,
      expiryTimestampMs: Date.now() + 86400000,
      unlimitedInventory: true,
      customProductLimit: 999999,
      unlimitedDailyInvoices: true,
      customDailyInvoiceLimit: 999999,
      maxDevices: 3,
      fullTime: true,
      notes: "",
      updatedByEmail: "leornardcano@gmail.com",
      assistantMode: "OFF",
      assistantWebSearch: false,
      assistantDailyTurns: 0,
      assistantDailyLiveMinutes: 0,
      assistantTurnsPerMinute: 6,
      assistantRoles: "ADMIN,SUPERVISOR",
      assistantWhenExhausted: "LOCAL",
      ordersEnabled: false,
      ordersLabel: "Pedidos",
      ordersRoles: "ADMIN,SUPERVISOR,CASHIER",
      catalogEnabled: true,
      catalogLabel: "Catálogo",
      catalogRoles: "ADMIN,SUPERVISOR",
      createdAt: pastDate(100),
      updatedAt: pastDate(100),
    })
  );

  // 2) Admin can create a license WITHOUT catalog* fields (proves they are NOT in hasAll)
  await assertSucceeds(
    adminDb.collection("account_licenses").doc("lic_legacy_writer").set({
      email: "legacy@gmail.com",
      ownerUid: ALICE_UID,
      active: true,
      status: "ACTIVE",
      planCode: "1_MONTH",
      planLabel: "1 Mes",
      durationMonths: 1,
      activatedAtMs: Date.now() - 1000,
      expiryTimestampMs: Date.now() + 86400000,
      unlimitedInventory: true,
      customProductLimit: 999999,
      unlimitedDailyInvoices: true,
      customDailyInvoiceLimit: 999999,
      maxDevices: 3,
      fullTime: true,
      notes: "",
      updatedByEmail: "leornardcano@gmail.com",
      assistantMode: "OFF",
      assistantWebSearch: false,
      assistantDailyTurns: 0,
      assistantDailyLiveMinutes: 0,
      assistantTurnsPerMinute: 6,
      assistantRoles: "ADMIN,SUPERVISOR",
      assistantWhenExhausted: "LOCAL",
      ordersEnabled: false,
      ordersLabel: "Pedidos",
      ordersRoles: "ADMIN,SUPERVISOR,CASHIER",
      createdAt: pastDate(100),
      updatedAt: pastDate(100),
    })
  );

  // 3) Admin can update catalog* fields
  await assertSucceeds(
    licRef.update({
      catalogEnabled: false,
      catalogLabel: "Tienda",
      catalogRoles: "ADMIN,SUPERVISOR,CASHIER",
      updatedAt: pastDate(50),
    })
  );

  // 4) Owner can create & update compact users/{uid}/catalog/state
  const stateRef = aliceDb.collection("users").doc(ALICE_UID).collection("catalog").doc("state");
  await assertSucceeds(
    stateRef.set({
      v: 1,
      slug: "bodega-la-esquina",
      negocioId: "0d6f3a2e-9c1b-4f7a-8e55-1c2d3e4f5a6b",
      pub: {
        A001: { p: true, f: 1766300000, s: 1 },
      },
      createdAt: pastDate(100),
      updatedAt: pastDate(100),
    })
  );
  await assertSucceeds(
    stateRef.update({
      pub: {
        A001: { p: false, f: 1766300001, s: 1 },
      },
      updatedAt: pastDate(50),
    })
  );

  // 5) Cross-user access denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("catalog").doc("state").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("catalog").doc("state").set({
      v: 1,
      slug: "hack",
      negocioId: "hack",
      pub: {},
      createdAt: pastDate(50),
      updatedAt: pastDate(50),
    })
  );

  // 6) Reject extra keys (e.g., fotoUrl)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("catalog").doc("bad_extra").set({
      v: 1,
      slug: "ok",
      negocioId: "ok",
      pub: {},
      fotoUrl: "https://forbidden",
      createdAt: pastDate(50),
      updatedAt: pastDate(50),
    })
  );

  // 7) Reject > 400 pub entries
  const bigPub = {};
  for (let i = 0; i < 401; i++) bigPub[`P${i}`] = { p: true, f: 0, s: i };
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("catalog").doc("bad_big").set({
      v: 1,
      slug: "ok",
      negocioId: "ok",
      pub: bigPub,
      createdAt: pastDate(50),
      updatedAt: pastDate(50),
    })
  );
});

