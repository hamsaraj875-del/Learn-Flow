//external modules
const express = require("express");
const database =require("../models/database");

//internal modules

const loginController = require("../controllers/loginController");
const loginRouter = express.Router();

loginRouter.post("/loggedIn",loginController.loggedIn);
loginRouter.post("/signUp",loginController.signUp);
loginRouter.post("/otp",loginController.otp);
loginRouter.post("/otp/resend",loginController.resendOtp);
loginRouter.post("/change/name",loginController.changeName);
loginRouter.post("/change/password",loginController.changePassword);
loginRouter.post("/login",loginController.login);
loginRouter.post("/logout",loginController.logout);


module.exports = loginRouter;

