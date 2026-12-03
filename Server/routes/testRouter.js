//external modules 

const express = require("express");

//internal modules

const testController = require("../controllers/testController");

const testRouter = express.Router();


testRouter.post("/mcq",testController.createMcqTest);
testRouter.post("/question",testController.createWrittenTest);
testRouter.post("/question/result",testController.questionTestResult);
testRouter.post("/written/document",upload.single("pdf"),testController.createWrittenDocumentTest);
testRouter.post("/mcq/result",testController.testResultUpdate);
testRouter.post("/mcq/document",upload.single("pdf"),testController.createMcqDocumentTest);


module.exports = testRouter;